"""Sign three local accounts into one emulator without touching existing user data."""
from device_studio import run

run("AccountSpaceFlows", "space", "three accounts, offline exit, device choice, guest carry, duplicate refusal and cancel sign-in", expected_tests=2)
