import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

# Tests must never write into the real threat-graph file.
os.environ["FRAUDSTRIKE_DB"] = ":memory:"
