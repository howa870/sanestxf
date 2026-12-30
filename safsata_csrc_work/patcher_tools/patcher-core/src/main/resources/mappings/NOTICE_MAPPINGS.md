# MobileConfig Mapping Attribution & License Notice

The bundled file `id_name_mapping.json` in this directory is generated reproducibly by
`scripts/mapping/merge_id_name_mapping.py` for Instagram version **`459.1.0.56.68`**.

## Sources

1. **Base mapping (`459.1.0.56.68`)**:
   - Repository: `kuntal-devrat/Melo`
   - Path: `docs/mappings/459.1.0.56.68.json`
   - License: **GNU General Public License v3.0 (GPLv3)** — redistribution of this file or
     derivative works must preserve GPLv3 attribution, copyright notices, and applicable
     source-availability obligations.

2. **Helper mappings (used strictly to enrich `group_NNNN` / `param_NN` placeholders)**:
   - Repository: `instafel/mappings`
   - Versions: `459.0.0.0.58`, `460.0.0.0.50`, `461.0.0.0.146`
   - License: Subject to the upstream `instafel/mappings` repository license terms.

## Notes

- Only `id_name_mapping.json` (pure `JSONArray` of `configId:configName[:paramId:paramName]*`
  strings) is embedded into the patched APK at `assets/mobileconfig/id_name_mapping.json`.
- `recommended_flags` files are intentionally **excluded**.
- Exact source hashes, final SHA-256, shifted-group audits, rejected candidates, and
  per-entry provenance are recorded in `id_name_mapping.report.json`.
- This file is for compatibility/readability with `venista.app.managers.OverridesManager`
  and must be reviewed against upstream licensing terms prior to public redistribution.
