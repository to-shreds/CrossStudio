# Crossword Studio recovery

The original 0.2.0 development workspace was recovered intact on December 7, 2026. Recovery is from the original source, not decompilation or a rebuild from 0.1.0. The complete recovered source contains 261 source/data/test/build-document files, including all 16 Java classes. This private repository is the application source and incremental checkpoint home. ProjectStatus controls release readiness.

Recovered artifacts verified before source changes:

- APK: Crossword-Studio-0.2.0.apk; 54,073,344 bytes; SHA-256 dbe95a051d10461195cddaec6325b9ca7afd216db76a070da39264f5674ad2f2.
- Original source archive: Crossword-Studio-0.2.0-recovered-source.zip; 2,592,258 bytes; SHA-256 988dd13044836f82dfe991332796b595cbd959ae4a0ed2d5006d84cc1d2b68d4.
- Recovered evidence: Crossword-Studio-0.2.0-recovered-evidence.zip; 6,785,254 bytes; SHA-256 ecb00c121d88a1b3bb2fba841da8330e6280c5e627596100c5f642cea21a2370.

The source archive manifest and ZIP integrity checks passed. No source modifications or build were performed before this recovery checkpoint. Do not commit signing keys, gateway credentials, dependency caches, or combined familiarity lists. The outstanding items listed at recovery (UI verification, history and rollback, the NYT profile) shipped in 0.3.0. The 0.2.0 source ZIP is preserved in the private `recovery-inputs-0.2.0` release; see HANDOFF.md for where the other recovered files are.
