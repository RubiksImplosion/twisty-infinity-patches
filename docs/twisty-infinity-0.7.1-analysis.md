# Twisty Infinity 0.7.1 ARM64 rotation-speed patch verification

## Build identity

- App: Twisty Infinity
- Package: `net.vasrakgames.twistyinfinity`
- Version name: `0.7.1`
- Version code: `17000024`
- Input: XAPK containing ARM64-v8a and armeabi-v7a splits
- Patched library: `lib/arm64-v8a/libproto17_android.so`
- XAPK SHA-256: `829d99b2c46f6374bd57caa0bddad2436c4bc4e05ee50e34938d22263a3aa3b6`
- ARM64 library SHA-256: `4fd8574fd8ede5e9436c2c39856fe4eea79cf8265e2d25def9751eb620bcb822`

The patch deliberately targets only the ARM64 library. The supplied XAPK also contains an armeabi-v7a split; that 32-bit library is not modified by this patch.

## Clock separation

The 0.7.1 analysis identifies the same important separation as the earlier builds:

- Simulation time advances using the full cube speed and drives solve completion and progression.
- Visual time advances using the frame delta multiplied by the speed capped at 16.0.

In the 0.7.1 binary, the revised `Sim_step_scaled` routine is at `0xAFBA60`, the normal simulation step is at `0xB01368`, and the big-number path is at `0xB009EC`. The scaled-step path calculates the full-speed simulation delta separately from the capped visual delta before passing them into the corresponding step paths.

The production patch lowers only the visual ceiling from 16.0 to 1.0. It does not clamp the simulation-speed calculation and does not edit score, reward, prestige, or balance formulas.

## Production instruction sites

The 0.7.1 patch contains 58 production sites:

| Area | Sites |
|---|---:|
| Simulation/clock advance | 7 |
| Main-screen draw look-ahead | 15 |
| Singularity-collapse draw look-ahead | 32 |
| Renderer speed values | 3 |
| Shared-register clamp substitution | 1 |
| **Total production sites** | **58** |

At `0xA99B28`, the patch changes the renderer comparison from register d9 to d11; d11 already contains 1.0. This avoids overwriting the shared d9 value.

The 0.7.1 code also has a revised per-tier structure (stride `0x2F0`) and updated simulation/visual offsets. The patch uses only the new 0.7.1 instruction table for this build; 0.7.0 addresses and structure offsets are not reused.

## Experimental solve-animation reset

A separate optional patch site is at `0xB05A98`. It replaces the visual-position store with a NOP so that a completed solve does not reset the visual phase.

- Expected original bytes: `01 79 36 FC`
- Replacement bytes: `1F 20 03 D5` (AArch64 NOP)
- Default: disabled

This experimental patch remains separate from the production rotation-speed patch because it may cause displayed cube colors to lag the authoritative scramble state. It should stay disabled unless device testing identifies a concrete solve-reset jitter issue.

## Binary verification

The uploaded XAPK and Claude mapping archive were checked against the ARM64 library extracted from that XAPK:

- All 58 of 58 production speed-limit sites matched their expected original bytes.
- The 1 experimental reset site matched its expected original bytes.
- All 59 mapped offsets were unique and within the native library.
- The Kotlin source offsets and expected/replacement instruction bytes matched the mapping manifest exactly.
- A byte-level simulation changed precisely the 58 production instructions and left the experimental reset instruction unchanged.
- The English version-label patch matched the 0.7.1 resource value `Version 0.7.1`; the replacement is `Version 0.7.1 Patched`.

The patch retains the previously verified 0.7.0 and 0.6.1 instruction tables. At runtime, each table is selected only when all of its expected original instructions match; an unsupported or already-patched library is rejected before any write is made.

## Test status and device checklist

Claude's handoff describes static analysis and a patch test against stand-ins for Morphe's API, not a real Morphe build or an in-game test. The project CI build for this release provides the actual project compilation check, but it cannot replace runtime testing on a device.

On a 0.7.1 ARM64 install, test:

1. Several ordinary cube families at high rotation speed; confirm steady animation and no snap-back.
2. Singularity collapse scenes specifically; confirm that the collapse draw path stays smooth.
3. Points accumulated over at least 60 seconds against stock on the same save.
4. Rapid successive solves, scramble transitions, and solve popups for visual lag or desynchronization.
5. A prolonged session on a high-level save to check for accumulated animation backlog.

Keep the experimental solve-animation-reset patch disabled during the initial test pass. No score or reward changes are included in this release.
