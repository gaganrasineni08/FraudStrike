"""Network inspector: follows the real redirect chain, looks up domain age (RDAP),
reads the TLS certificate and peeks at the final page for credential forms.

Everything network-facing is injectable so tests run offline.
Safety: every hop is resolved first and private/loopback addresses are refused
(the backend must never be tricked into probing its own network). Known gap:
httpx resolves again when connecting, so DNS rebinding is not fully prevented;
pin the resolved IP before any public deployment.
"""

from __future__ import annotations

import ipaddress
import re
import socket
import ssl
import time
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Callable
from urllib.parse import urljoin, urlsplit

import certifi
import httpx

from app.registry import registered_domain

USER_AGENT = ("Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 "
              "(KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36")
MAX_HOPS = 8
MAX_BODY = 200_000
META_REFRESH_RE = re.compile(r"""<meta[^>]+http-equiv=["']?refresh["']?[^>]*content=["'][^"']*url=([^"'>\s]+)""", re.I)
JS_REDIRECT_RE = re.compile(r"""(?:window\.)?location(?:\.href)?\s*=\s*["'](https?://[^"']+)["']""", re.I)
PASSWORD_RE = re.compile(r"""<input[^>]+type=["']?password""", re.I)
CARD_WORDS = ("card number", "cvv", "expiry date", "atm pin", "upi pin", "mpin", "debit card")


class BlockedAddress(Exception):
    pass


class Unresolvable(Exception):
    pass


@dataclass
class NetworkReport:
    start_url: str
    hops: list[str] = field(default_factory=list)
    final_url: str | None = None
    final_status: int | None = None
    domain: str | None = None
    domain_age_days: int | None = None
    registrar: str | None = None
    cert: dict | None = None
    cert_error: str | None = None
    page_asks: list[str] = field(default_factory=list)
    blocked: str | None = None
    errors: list[str] = field(default_factory=list)


# ---------------- default (real) network functions ----------------

def default_resolver(host: str) -> list[str]:
    return sorted({info[4][0] for info in socket.getaddrinfo(host, None)})


def default_rdap(domain: str, timeout: float = 4.0) -> dict | None:
    r = httpx.get(f"https://rdap.org/domain/{domain}", timeout=timeout, follow_redirects=True,
                  headers={"Accept": "application/rdap+json"})
    return r.json() if r.status_code == 200 else None


def default_cert(host: str, timeout: float = 4.0) -> dict:
    # certifi's CA bundle: python.org builds on macOS ship without a usable system store.
    ctx = ssl.create_default_context(cafile=certifi.where())
    with socket.create_connection((host, 443), timeout=timeout) as sock:
        with ctx.wrap_socket(sock, server_hostname=host) as tls:
            return tls.getpeercert()


# ---------------- helpers ----------------

def is_public(ip: str) -> bool:
    addr = ipaddress.ip_address(ip)
    return addr.is_global and not addr.is_multicast


def parse_rdap(data: dict, now: datetime) -> tuple[int | None, str | None]:
    age = None
    for ev in data.get("events", []):
        if ev.get("eventAction") == "registration" and ev.get("eventDate"):
            created = datetime.fromisoformat(ev["eventDate"].replace("Z", "+00:00"))
            if created.tzinfo is None:
                created = created.replace(tzinfo=timezone.utc)
            age = max(0, (now - created).days)
    registrar = None
    for ent in data.get("entities", []):
        if "registrar" in ent.get("roles", []):
            for item in (ent.get("vcardArray") or [None, []])[1]:
                if item and item[0] == "fn":
                    registrar = item[3]
    return age, registrar


def summarise_cert(cert: dict, now: datetime) -> dict:
    def name(seq):
        return ", ".join(v for rdn in seq for k, v in rdn if k in ("organizationName", "commonName"))

    not_before = datetime.strptime(cert["notBefore"], "%b %d %H:%M:%S %Y %Z").replace(tzinfo=timezone.utc)
    not_after = datetime.strptime(cert["notAfter"], "%b %d %H:%M:%S %Y %Z").replace(tzinfo=timezone.utc)
    return {
        "issuer": name(cert.get("issuer", ())),
        "subject": name(cert.get("subject", ())),
        "issued_days_ago": max(0, (now - not_before).days),
        "expires_in_days": (not_after - now).days,
        "san_count": len(cert.get("subjectAltName", ())),
    }


class TTLCache:
    def __init__(self, ttl: float):
        self.ttl, self._d = ttl, {}

    def get(self, key):
        hit = self._d.get(key)
        return hit[1] if hit and time.time() - hit[0] < self.ttl else None

    def put(self, key, value):
        self._d[key] = (time.time(), value)


# ---------------- inspector ----------------

class NetworkInspector:
    def __init__(
        self,
        transport: httpx.BaseTransport | None = None,
        rdap: Callable[[str], dict | None] = default_rdap,
        cert: Callable[[str], dict] = default_cert,
        resolver: Callable[[str], list[str]] = default_resolver,
        timeout: float = 4.0,
        now: Callable[[], datetime] = lambda: datetime.now(timezone.utc),
    ):
        self.client = httpx.Client(transport=transport, timeout=timeout, follow_redirects=False,
                                   headers={"User-Agent": USER_AGENT, "Accept": "text/html,*/*"})
        self.rdap, self.cert, self.resolver, self.now = rdap, cert, resolver, now
        self.timeout = timeout
        self._dns_pool = ThreadPoolExecutor(max_workers=4)
        self._rdap_cache = TTLCache(24 * 3600)
        self._cert_cache = TTLCache(3600)

    def _resolve(self, host: str) -> list[str]:
        try:
            return self._dns_pool.submit(self.resolver, host).result(timeout=self.timeout)
        except (OSError, TimeoutError) as e:
            raise Unresolvable(f"{host} could not be found (DNS)") from e

    def _guard(self, host: str) -> None:
        ips = [host] if _is_ip(host) else self._resolve(host)
        if not ips or not all(is_public(ip) for ip in ips):
            raise BlockedAddress(f"{host} points to a private or reserved network address")

    def follow(self, url: str, report: NetworkReport) -> None:
        current = url
        for _ in range(MAX_HOPS + 1):
            host = urlsplit(current).hostname or ""
            self._guard(host)
            report.hops.append(current)
            with self.client.stream("GET", current) as resp:
                report.final_status = resp.status_code
                if resp.is_redirect and resp.headers.get("location"):
                    current = urljoin(current, resp.headers["location"])
                    continue
                body = _read_limited(resp)
            nxt = _html_redirect(body)
            if nxt and nxt != current and len(report.hops) <= MAX_HOPS:
                current = urljoin(current, nxt)
                continue
            report.final_url = current
            report.page_asks = _page_asks(body)
            return
        report.final_url = current
        report.errors.append("too many redirects")

    def inspect(self, url: str) -> NetworkReport:
        report = NetworkReport(start_url=url)
        try:
            self.follow(url, report)
        except BlockedAddress as e:
            report.blocked = str(e)
            return report
        except Unresolvable as e:
            report.errors.append(str(e))
            return report
        except httpx.HTTPError as e:
            report.errors.append(f"page fetch failed: {type(e).__name__}")

        final = report.final_url or (report.hops[-1] if report.hops else url)
        parts = urlsplit(final)
        host = parts.hostname or ""
        report.domain = registered_domain(host) if host else None

        with ThreadPoolExecutor(max_workers=2) as pool:
            rdap_f = pool.submit(self._lookup_rdap, report.domain) if report.domain and not _is_ip(host) else None
            cert_f = pool.submit(self._lookup_cert, host) if parts.scheme == "https" and host else None
            if rdap_f:
                try:
                    report.domain_age_days, report.registrar = rdap_f.result()
                except Exception as e:  # noqa: BLE001 - any lookup failure = incomplete, never fatal
                    report.errors.append(f"domain age lookup failed: {type(e).__name__}")
            if cert_f:
                try:
                    report.cert = cert_f.result()
                except ssl.SSLCertVerificationError as e:
                    report.cert_error = e.verify_message or "certificate could not be verified"
                except Exception as e:  # noqa: BLE001
                    report.errors.append(f"certificate check failed: {type(e).__name__}")
        return report

    def _lookup_rdap(self, domain: str):
        cached = self._rdap_cache.get(domain)
        if cached is not None:
            return cached
        data = self.rdap(domain)
        if not data:
            raise LookupError("no RDAP data")
        result = parse_rdap(data, self.now())
        self._rdap_cache.put(domain, result)
        return result

    def _lookup_cert(self, host: str):
        cached = self._cert_cache.get(host)
        if cached is not None:
            return cached
        result = summarise_cert(self.cert(host), self.now())
        self._cert_cache.put(host, result)
        return result


def _is_ip(host: str) -> bool:
    try:
        ipaddress.ip_address(host)
        return True
    except ValueError:
        return False


def _read_limited(resp: httpx.Response) -> str:
    if "html" not in resp.headers.get("content-type", "html"):
        return ""
    chunks, size = [], 0
    for chunk in resp.iter_bytes():
        chunks.append(chunk)
        size += len(chunk)
        if size >= MAX_BODY:
            break
    return b"".join(chunks)[:MAX_BODY].decode(resp.encoding or "utf-8", errors="replace")


def _html_redirect(body: str) -> str | None:
    m = META_REFRESH_RE.search(body) or JS_REDIRECT_RE.search(body)
    return m.group(1) if m else None


def _page_asks(body: str) -> list[str]:
    low = body.lower()
    asks = []
    if PASSWORD_RE.search(body):
        asks.append("password")
    if any(w in low for w in CARD_WORDS):
        asks.append("card")
    if "otp" in low and "<input" in low:
        asks.append("otp")
    return asks
