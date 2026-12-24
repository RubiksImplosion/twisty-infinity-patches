# Patches

> Generated from `patches-list.json` — **v1.0.0-dev.7** (`dev`) · **6 patches** across **1 app** · back to [README](README.md)

---

## Twisty Infinity (net.vasrakgames.twistyinfinity)

**Supported versions:** `0.6.1`

| Patch | Details |
|---|---|
| **Legacy: lock Universe and Singularity rotation boosts** | Deprecated legacy implementation. This changes progression speed through balance values; replaced by the separate simulation and animation clocks patch. |
| **Legacy: lock cube animation to base speed** | Deprecated legacy implementation. Replaced by the separate simulation and animation clocks patch; do not enable alongside it. |
| **Legacy: synchronize cube state to animation speed** | Deprecated legacy implementation. This changes actual simulation progression and slows solves; replaced by the separate simulation and animation clocks patch. |
| **Mark patched version** | Adds a Patched suffix to the English version label in Settings. |
| **Separate simulation and animation clocks (1x visual cap)** | Preserves full simulation time while capping visual-time advancement at 1x across core, special-cube, and render update paths. |
| **Stop solve animation resets (experimental)** | Prevents the visual phase offset from resetting at each completed solve. May cause displayed cube colors to lag behind the actual scramble state. |

---
