"""Cue-word matching shared by the SMS and UPI analyzers."""

from __future__ import annotations

import re
from collections.abc import Iterable

# Short cues that also occur inside everyday words ("fir" in "confirm", "won" in "won't",
# "fine" in "refined"), so they only count as whole words. Other cues match anywhere.
WHOLE_WORD_CUES = {
    "fir": re.compile(r"(?<![a-z])firs?(?![a-z])"),
    "court": re.compile(r"(?<![a-z])courts?(?![a-z])"),
    "won": re.compile(r"(?<![a-z])won(?![a-z]|['’]t)"),
    "fine": re.compile(r"(?<![a-z])fine[sd]?(?![a-z])"),
}


def has_cue(text: str, cues: Iterable[str]) -> bool:
    """True if the text contains any of the (lower-case) cues."""
    low = text.lower()
    return any(WHOLE_WORD_CUES[c].search(low) if c in WHOLE_WORD_CUES else c in low for c in cues)
