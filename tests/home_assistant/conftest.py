"""Loads the parts of the integration that need no Home Assistant, as the package `integration`."""

import sys
import types
from pathlib import Path

import pytest

package = types.ModuleType("integration")
# Importing the package itself would need Home Assistant.
package.__path__ = [str(Path(__file__).resolve().parents[2] / "custom_components/local_wearable")]
sys.modules["integration"] = package

from integration.store import Store  # noqa: E402

HOUR = 1_800_000_000 - 1_800_000_000 % 3600


@pytest.fixture
def store(tmp_path):
    store = Store(tmp_path / "test.db")
    yield store
    store.close()


def add_wearable(store, user="user", address="02:00:00:00:00:01", owner="Alex"):
    return store.save_wearable(user, address, owner, str.lower, "V1", 75, HOUR)
