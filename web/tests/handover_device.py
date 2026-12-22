"""Check room transfer and export using synthetic memberships in a local Studio."""
from device_studio import run

run("HandoverFlows", "review", "transfer, personal statistics, local statement, revocation, stale links and limited report evidence", expected_tests=2)
