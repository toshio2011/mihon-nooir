# Mihon upstream review — 30 November 2026

- Latest stable: [v0.21.3](https://github.com/mihonapp/mihon/releases/tag/v0.21.3), published 2026-10-25 UTC.
- MihonNooir pins the exact same commit: `feadad5e1e2bf638be6e2ca317d11657b09d4596`.
- Reviewed upstream main head `32c9e5bd5e6934811a2b0556676bf70e6433f282`; comparison against v0.21.3: 110 ahead, 50 behind. Not a simple fast-forward. [Compare](https://github.com/mihonapp/mihon/compare/v0.21.3...32c9e5bd5e6934811a2b0556676bf70e6433f282).
- Development fixes worth evaluating: cancelled page response reading, prioritizing the selected page, loading ahead only in the active chapter, list identity, missing activity handlers, wheel picker empty items, source WebView user agent. These are **not** integrated yet.
- Reviewed missing-activity fix [ad4e9ed](https://github.com/mihonapp/mihon/commit/ad4e9ed0163ecf49a6d7e5be66393d1c09b29c24): spans settings, reader, extensions, resources and shared context helpers. Do not blindly cherry-pick main into the stable overlay.
- Preserve legacy .tachibk restoration and compatible extension recovery. Before any next stable upgrade, verify backup migration, reader, extension loading, chapter downloads, all Nooir conversion/transfer flows, self-update safety, stable signing and in-place installation. Keep the stable pin unchanged until the candidate passes.

No Android upstream version change is warranted by the current stable release check.
