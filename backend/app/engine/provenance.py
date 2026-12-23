"""Identity & Provenance Engine.

Answers "is this really who it says it is?" by checking every piece of
technical evidence (SMS sender ID, link domains, website domain, certificate
organisation, UPI ID) against the Trusted Entity Registry for the organisation
the object CLAIMS to be. It never tries to name the real attacker - it only
reports which evidence fits the claim and which does not.

Level rules:
  any evidence contradicts the claim          -> MISMATCH
  all evidence fits (at least one piece)      -> VERIFIED
  some fits, rest unknown                     -> PARTIALLY VERIFIED
  nothing can be checked / nothing is claimed -> UNVERIFIED
"""

from __future__ import annotations

import re

from app.models import (
    Evidence, EvidenceStatus, Severity, Signal, TrustPassport, VerificationLevel,
)
from app.analyzers.url import SHORTENERS
from app.registry import (
    Entity, Registry, get_registry, is_phone_number, normalise_sender, registered_domain,
)

M, X, U = EvidenceStatus.MATCH, EvidenceStatus.MISMATCH, EvidenceStatus.UNKNOWN


def sender_evidence(claimed: Entity, sender: str, registry: Registry) -> Evidence:
    header = normalise_sender(sender)
    owner = registry.by_sms_header(sender)
    if owner is claimed:
        return Evidence(check="sender_id", value=header, status=M,
                        detail=f"'{header}' is a registered sender ID of {claimed.name}.")
    if owner:
        return Evidence(check="sender_id", value=header, status=X,
                        detail=f"'{header}' belongs to {owner.name}, not {claimed.name}.")
    if is_phone_number(sender):
        return Evidence(check="sender_id", value="mobile number", status=X,
                        detail=f"Sent from an ordinary mobile number; {claimed.name} uses registered sender IDs.")
    return Evidence(check="sender_id", value=header, status=X,
                    detail=f"'{header}' is not one of {claimed.name}'s registered sender IDs.")


def domain_evidence(claimed: Entity, host: str, registry: Registry, check: str) -> Evidence:
    owner = registry.by_domain(host)
    if owner is claimed:
        return Evidence(check=check, value=host, status=M,
                        detail=f"{host} is an official {claimed.name} domain.")
    if registered_domain(host) in SHORTENERS:
        return Evidence(check=check, value=host, status=U,
                        detail="Shortened link; its real destination has not been checked yet.")
    if owner:
        return Evidence(check=check, value=host, status=X,
                        detail=f"{host} belongs to {owner.name}, not {claimed.name}.")
    return Evidence(check=check, value=host, status=X,
                    detail=f"{host} is not an official {claimed.name} domain.")


def certificate_evidence(claimed: Entity, subject: str) -> Evidence:
    """OV/EV certificates name the organisation; DV ones (most phishing) only name the host."""
    words = set(re.findall(r"[a-z0-9]+", subject.lower()))
    names = set(re.findall(r"[a-z0-9]+", claimed.name.lower())) - {"of", "the", "bank", "india", "ltd"}
    if words & (names | set(claimed.brand_keywords)):
        return Evidence(check="certificate", value=subject, status=M,
                        detail=f"The website's certificate is issued to {claimed.name}.")
    return Evidence(check="certificate", value=subject or "none", status=U,
                    detail="The certificate does not name the organisation (common for ordinary sites).")


def upi_evidence(claimed: Entity, vpa: str) -> Evidence:
    if vpa in {v.lower() for v in claimed.official_vpas}:
        return Evidence(check="upi_id", value=vpa, status=M, detail=f"{vpa} is a verified {claimed.name} UPI ID.")
    user = vpa.split("@")[0]
    if user.isdigit() and len(user) >= 10:
        return Evidence(check="upi_id", value=vpa, status=X,
                        detail=f"{vpa} is a personal mobile-number UPI ID, not a business account.")
    return Evidence(check="upi_id", value=vpa, status=U,
                    detail=f"{vpa} is not in FraudStrike's list of verified {claimed.name} UPI IDs.")


def level_from(evidence: list[Evidence]) -> VerificationLevel:
    statuses = {e.status for e in evidence}
    if X in statuses:
        return VerificationLevel.MISMATCH
    if statuses == {M}:
        return VerificationLevel.VERIFIED
    if M in statuses:
        return VerificationLevel.PARTIAL
    return VerificationLevel.UNVERIFIED


def build_passport(
    claimed_name: str | None,
    observed: dict[str, str],
    *,
    sender: str | None = None,
    website_host: str | None = None,
    link_hosts: list[str] | None = None,
    cert_subject: str | None = None,
    vpa: str | None = None,
    registry: Registry | None = None,
) -> tuple[TrustPassport, list[Signal]]:
    """Recompute the passport from all evidence; return it plus any NEW cross-evidence signals."""
    registry = registry or get_registry()
    claimed = registry.by_name(claimed_name)
    signals: list[Signal] = []

    if claimed is None:
        # No registry organisation claimed: a website on an official domain still proves itself.
        owner = registry.by_domain(website_host) if website_host else None
        if owner:
            ev = [domain_evidence(owner, website_host, registry, "website_domain")]
            return TrustPassport(claimed_entity=owner.name, observed=observed,
                                 level=level_from(ev), evidence=ev), signals
        return TrustPassport(claimed_entity=claimed_name, observed=observed,
                             level=VerificationLevel.UNVERIFIED), signals

    evidence: list[Evidence] = []
    if sender:
        evidence.append(sender_evidence(claimed, sender, registry))
    if website_host:
        evidence.append(domain_evidence(claimed, website_host, registry, "website_domain"))
    for host in dict.fromkeys(link_hosts or []):
        ev = domain_evidence(claimed, host, registry, "link_domain")
        evidence.append(ev)
        if ev.status == X:
            signals.append(Signal(
                code="provenance.link_not_official", severity=Severity.HIGH, source="provenance",
                message=f"The message claims to be from {claimed.name}, but its link goes to {host}, "
                        f"which is not an official {claimed.name} website."))
    if cert_subject is not None and website_host:
        cert_ev = certificate_evidence(claimed, cert_subject)
        if cert_ev.status == M:  # a certificate naming the organisation supports the claim;
            evidence.append(cert_ev)  # one that doesn't proves nothing either way
    if vpa:
        evidence.append(upi_evidence(claimed, vpa))

    passport = TrustPassport(claimed_entity=claimed.name, observed=observed,
                             level=level_from(evidence), evidence=evidence)

    sender_ok = any(e.check == "sender_id" and e.status == M for e in evidence)
    link_bad = any(e.check == "link_domain" and e.status == X for e in evidence)
    if sender_ok and link_bad:
        signals.append(Signal(
            code="provenance.trusted_sender_bad_link", severity=Severity.HIGH, source="provenance",
            message=f"The sender ID looks like {claimed.name}, but the link does not. Sender IDs can be "
                    "spoofed; trust the link's real destination, not the sender name."))
    return passport, signals
