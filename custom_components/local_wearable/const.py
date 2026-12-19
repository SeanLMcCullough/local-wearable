"""Constants for Local Wearable."""

from typing import Final

DOMAIN: Final = "local_wearable"
DATABASE: Final = "local_wearable.db"

HEART_RATE: Final = "heart_rate"
STEPS: Final = "steps"
BLOOD_OXYGEN: Final = "blood_oxygen"
SLEEP_STAGE: Final = "sleep_stage"
ACTIVE_ENERGY: Final = "active_energy"
SLEEP: Final = "sleep"
"""Hours asleep each night, worked out from the stages."""
METRICS: Final = frozenset({HEART_RATE, STEPS, BLOOD_OXYGEN, SLEEP_STAGE, ACTIVE_ENERGY})

SIGNAL_NEW_WEARABLE: Final = f"{DOMAIN}_new_wearable"
SIGNAL_UPDATE: Final = f"{DOMAIN}_update_{{}}"
