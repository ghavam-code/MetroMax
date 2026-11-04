"""Tunable thresholds for labeling and promotion.

Everything that decides "is this report trustworthy?" lives here so the rules
can be tuned without touching the algorithms.
"""

from dataclasses import dataclass


@dataclass(frozen=True)
class LabelingConfig:
    # A survey mark labels the scans around it that keep the mark's serving cell,
    # within this window (the cell usually changes when the train leaves).
    mark_before_ms: int = 30_000
    mark_after_ms: int = 30_000
    # "Yes, I'm at X" answers are less deliberate than a survey tap.
    confirm_window_ms: int = 20_000

    # A stop is a run of STILL scans at least this long.
    min_stop_ms: int = 10_000
    # Time between two consecutive stops must look like a metro hop.
    min_hop_ms: int = 35_000
    max_hop_ms: int = 8 * 60_000
    # A stop counts as "known" when verified cells agree on one station this strongly.
    known_stop_min_share: float = 0.7
    # At most this many unknown stops may sit between two known ones.
    max_sandwich_gap: int = 3

    survey_confidence: float = 1.0
    confirm_confidence: float = 0.6
    sandwich_confidence: float = 0.8
    # BRT: a precise fix standing by a station's platform (see labeling.gps_labels).
    gps_confidence: float = 0.9
    gps_max_accuracy_m: float = 20.0
    gps_max_distance_m: float = 30.0
    gps_max_speed_mps: float = 1.5


@dataclass(frozen=True)
class PromotionConfig:
    # Consensus needed before a crowd-sourced mapping is shipped to phones.
    min_devices: int = 3
    min_days: int = 2
    min_weight: float = 3.0
    # A cell may legitimately cover neighbouring stations, but not far-apart ones.
    max_station_hops: int = 2
    # Stations with less than this share of a cell's weight are ignored for conflicts.
    conflict_min_share: float = 0.15
    # Below this share a mapping is rejected outright.
    reject_below_share: float = 0.05

    # Weight of one device's evidence by role ('user' uses the device's trust).
    role_weight = {"admin": 1.0, "trusted": 1.0, "user": None, "blocked": 0.0}

    # Neighbour (pci, arfcn) evidence is ambiguous; it needs more support.
    neighbor_min_samples: int = 5
    # Even an admin's evidence needs a few samples: right after arriving, one SIM is often
    # still camped on the previous station's cell (seen on the first rides), and a single
    # such scan must not map that cell to this station.
    min_admin_samples: int = 3


LABELING = LabelingConfig()
PROMOTION = PromotionConfig()
