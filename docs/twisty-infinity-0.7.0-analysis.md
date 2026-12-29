# Twisty Infinity 0.7.0 ARM64 patch analysis

## Build identity

- App: Twisty Infinity
- Package: `net.vasrakgames.twistyinfinity`
- App version: `0.7.0`
- Version code: `17000023`
- Input: ARM64-v8a XAPK
- Native library: `lib/arm64-v8a/libproto17_android.so`
- SHA-256: `5fda8e7ca5813bbc4ff8087850558de08f40bace1cf06414488c0016ac0ad2d7`

## Design

The game maintains independent simulation and visual clocks:

- Simulation time advances using the full speed multiplier and drives solve completion and progression.
- Visual time advances using a speed multiplier capped at 16.0.

The patch changes only the visual-time ceiling from 16.0 to 1.0. It does not clamp the simulation-speed calculation or edit scoring, rewards, or balance values.

The 0.7.0 analysis identifies 58 production instruction sites:

| Area | Sites |
|---|---:|
| Simulation/clock advance paths | 7 |
| Main-screen draw look-ahead | 15 |
| Singularity-collapse draw look-ahead | 32 |
| Renderer speed values | 3 |
| Shared-register clamp substitution | 1 |
| **Total production sites** | **58** |

The renderer substitution at `0xA87CD4` changes the comparison register from d9 to d11, which already contains 1.0. It avoids changing a shared register used elsewhere.

A separate experimental solve-visual-reset change is at `0xC9BC44`. It remains a separate patch, disabled by default.

## Binary verification performed before integration

Every expected original instruction from Claude's 0.7.0 mapping was checked against the ARM64 library extracted from the supplied XAPK:

- 58 of 58 production sites matched.
- 1 of 1 experimental reset site matched.
- All 59 offsets were unique and within the native library.
- A local byte-level simulation changed exactly the 58 production sites and left the experimental reset instruction unchanged.

The patch source retains 0.6.1 support as a separate, exact-instruction-validated build table. At runtime it chooses the one build for which every expected instruction matches; an unknown or already-patched library is rejected before any write is made.

## Device-test checklist

This is static analysis and binary verification only; the 0.7.0 patch has not yet been tested in the game on a device.

1. Check each cube family at high rotation speed for calm rotation and no snap-back.
2. Test Singularity collapse scenes specifically.
3. Compare points accumulated over at least 60 seconds with stock on the same save.
4. Watch for accumulated solve popups, lag, and visual desynchronization.
5. Keep the experimental solve-animation-reset patch disabled unless testing reveals a concrete jitter/stuck-animation issue; it may make displayed colors lag the authoritative scramble state.
