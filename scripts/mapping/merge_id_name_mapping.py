#!/usr/bin/env python3
"""
Reproducible, strict merger for Instagram MobileConfig id_name_mapping.json.

Base source:
  - kuntal-devrat/Melo 459.1.0.56.68 (GPLv3)

Helper sources (checked closest version first):
  - instafel/mappings 459.0.0.0.58
  - instafel/mappings 460.0.0.0.50
  - instafel/mappings 461.0.0.0.146

Strict rules:
  1. Never overwrite any real (non-placeholder) config or param name in the base.
  2. Never add any configId or paramId absent from the base.
  3. Only replace placeholders matching ^group_\\d+$ or ^param_\\d+$.
  4. Reject empty, malformed, colon-containing, whitespace-containing, placeholder,
     or pure-numeric (^\\d+$) candidate names.
  5. For placeholder configs whose paramId set shifted across helper versions
     (the 17 shifted groups), require strict evidence:
       - No conflicting real param names among overlapping params.
       - For param_NN inside a shifted config: require either
         (a) >= 2 helper sources agreeing on the exact name, OR
         (b) exact same param count and 100% agreement on all existing real params.
       - For group_NNNN inside a shifted config: require either
         (a) >= 2 helper sources agreeing on the exact name, OR
         (b) exact same param count and 100% agreement on all existing real params.
       - Otherwise leave placeholder unchanged and record in report as rejected/ambiguous.
  6. Never merge recommended_flags into id_name_mapping.json (output is a pure JSONArray
     compatible with OverridesManager.parseMappingFile(JSONArray)).
  7. Emit a full attribution report JSON with source SHA-256 digests and per-entry provenance.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import sys
import urllib.request
from typing import Dict, List, Tuple

BASE_SOURCE = {
    "id": "melo_459.1.0.56.68",
    "repo": "kuntal-devrat/Melo",
    "version": "459.1.0.56.68",
    "license": "GPL-3.0",
    "url": "https://raw.githubusercontent.com/kuntal-devrat/Melo/HEAD/docs/mappings/459.1.0.56.68.json",
}

HELPER_SOURCES = [
    {
        "id": "instafel_459.0.0.0.58",
        "repo": "instafel/mappings",
        "version": "459.0.0.0.58",
        "license": "See upstream instafel/mappings repository",
        "url": "https://raw.githubusercontent.com/instafel/mappings/main/459.0.0.0.58.json",
    },
    {
        "id": "instafel_460.0.0.0.50",
        "repo": "instafel/mappings",
        "version": "460.0.0.0.50",
        "license": "See upstream instafel/mappings repository",
        "url": "https://raw.githubusercontent.com/instafel/mappings/main/460.0.0.0.50.json",
    },
    {
        "id": "instafel_461.0.0.0.146",
        "repo": "instafel/mappings",
        "version": "461.0.0.0.146",
        "license": "See upstream instafel/mappings repository",
        "url": "https://raw.githubusercontent.com/instafel/mappings/main/461.0.0.0.146.json",
    },
]

RE_GROUP_PH = re.compile(r"^group_\d+$")
RE_PARAM_PH = re.compile(r"^param_\d+$")
RE_NUM = re.compile(r"^\d+$")
RE_SAFE_NAME = re.compile(r"^[A-Za-z0-9_.\-$]+$")


def sha256_bytes(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def fetch_json_bytes(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "INSTAVION-Mapping-Merger/1.0"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        if resp.status != 200:
            raise RuntimeError(f"HTTP {resp.status} for {url}")
        return resp.read()


def is_valid_real_name(name: str, is_config: bool) -> bool:
    if not name or not isinstance(name, str):
        return False
    if RE_NUM.match(name):
        return False
    if is_config and RE_GROUP_PH.match(name):
        return False
    if (not is_config) and RE_PARAM_PH.match(name):
        return False
    if ":" in name or any(c.isspace() for c in name):
        return False
    if not RE_SAFE_NAME.match(name):
        return False
    return True


def parse_mapping_array(raw: bytes, label: str) -> Tuple[List[dict], Dict[str, dict], dict]:
    data = json.loads(raw.decode("utf-8"))
    if not isinstance(data, list) or not data:
        raise ValueError(f"{label}: expected non-empty JSONArray")
    ordered: List[dict] = []
    by_cid: Dict[str, dict] = {}
    bad_fmt = 0
    dup_cid = 0
    dup_pid = 0
    empty_tokens = 0
    ph_configs = 0
    ph_params = 0
    total_params = 0

    for entry in data:
        if not isinstance(entry, str) or not entry:
            bad_fmt += 1
            continue
        parts = entry.split(":")
        if len(parts) < 2 or not RE_NUM.match(parts[0]) or not parts[1]:
            bad_fmt += 1
            continue
        cid, cname = parts[0], parts[1]
        if cid in by_cid:
            dup_cid += 1
            continue
        if (len(parts) - 2) % 2 != 0:
            bad_fmt += 1
            continue
        params_order: List[str] = []
        params: Dict[str, str] = {}
        for i in range(2, len(parts), 2):
            pid, pname = parts[i], parts[i + 1]
            if not RE_NUM.match(pid):
                bad_fmt += 1
                continue
            if pname == "":
                empty_tokens += 1
            if pid in params:
                dup_pid += 1
                continue
            params_order.append(pid)
            params[pid] = pname
            total_params += 1
            if RE_PARAM_PH.match(pname):
                ph_params += 1
        if RE_GROUP_PH.match(cname):
            ph_configs += 1
        rec = {
            "cid": cid,
            "cname": cname,
            "params_order": params_order,
            "params": params,
        }
        ordered.append(rec)
        by_cid[cid] = rec

    stats = {
        "configs": len(ordered),
        "params": total_params,
        "placeholder_configs": ph_configs,
        "placeholder_params": ph_params,
        "bad_fmt": bad_fmt,
        "dup_cid": dup_cid,
        "dup_pid": dup_pid,
        "empty_tokens": empty_tokens,
    }
    if bad_fmt or dup_cid or dup_pid or empty_tokens:
        raise ValueError(f"{label}: validation failed {stats}")
    return ordered, by_cid, stats


def serialize_mapping(ordered: List[dict]) -> bytes:
    arr: List[str] = []
    for rec in ordered:
        parts = [rec["cid"], rec["cname"]]
        for pid in rec["params_order"]:
            parts.append(pid)
            parts.append(rec["params"][pid])
        arr.append(":".join(parts))
    return (json.dumps(arr, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")


def main() -> int:
    out_dir = sys.argv[1] if len(sys.argv) > 1 else "safsata_csrc_work/patcher_tools/patcher-core/src/main/resources/mappings"
    os.makedirs(out_dir, exist_ok=True)
    out_map_path = os.path.join(out_dir, "id_name_mapping.json")
    out_report_path = os.path.join(out_dir, "id_name_mapping.report.json")

    print(f"Downloading base: {BASE_SOURCE['id']} ...")
    base_bytes = fetch_json_bytes(BASE_SOURCE["url"])
    base_sha = sha256_bytes(base_bytes)
    ordered, base_by_cid, base_stats = parse_mapping_array(base_bytes, BASE_SOURCE["id"])
    print(f"  Base OK: {base_stats} sha256={base_sha}")

    helpers = []
    for hs in HELPER_SOURCES:
        print(f"Downloading helper: {hs['id']} ...")
        hb = fetch_json_bytes(hs["url"])
        hsha = sha256_bytes(hb)
        _, h_by_cid, h_stats = parse_mapping_array(hb, hs["id"])
        print(f"  Helper OK: {h_stats} sha256={hsha}")
        helpers.append({"meta": hs, "sha256": hsha, "size": len(hb), "stats": h_stats, "by_cid": h_by_cid})

    # Track real config names already in base to detect duplicate config name collisions
    existing_real_cnames = {r["cname"]: r["cid"] for r in ordered if not RE_GROUP_PH.match(r["cname"])}

    promoted_configs: List[dict] = []
    promoted_params: List[dict] = []
    rejected_configs: List[dict] = []
    rejected_params: List[dict] = []
    shifted_config_audit: List[dict] = []
    unresolved_configs: List[dict] = []
    unresolved_params: List[dict] = []

    for rec in ordered:
        cid = rec["cid"]
        base_is_ph_cfg = bool(RE_GROUP_PH.match(rec["cname"]))
        base_ph_pids = [pid for pid in rec["params_order"] if RE_PARAM_PH.match(rec["params"][pid])]
        base_pid_set = set(rec["params_order"])

        if not base_is_ph_cfg and not base_ph_pids:
            continue

        # Detect whether this placeholder config shifted paramId sets in any helper
        helper_diffs = []
        param_conflicts = []
        for h in helpers:
            hid = h["meta"]["id"]
            hrec = h["by_cid"].get(cid)
            if not hrec:
                helper_diffs.append({"source": hid, "present": False})
                continue
            h_pid_set = set(hrec["params"].keys())
            if h_pid_set != base_pid_set:
                helper_diffs.append({
                    "source": hid,
                    "present": True,
                    "base_param_count": len(base_pid_set),
                    "helper_param_count": len(h_pid_set),
                    "missing_in_helper": sorted(base_pid_set - h_pid_set, key=int)[:20],
                    "extra_in_helper": sorted(h_pid_set - base_pid_set, key=int)[:20],
                })
            # Check non-placeholder params in base for any conflicting name in helper
            for pid in rec["params_order"]:
                bname = rec["params"][pid]
                if RE_PARAM_PH.match(bname):
                    continue
                if pid in hrec["params"] and hrec["params"][pid] != bname:
                    param_conflicts.append({
                        "source": hid,
                        "pid": pid,
                        "base_name": bname,
                        "helper_name": hrec["params"][pid],
                    })

        is_shifted = any(d.get("present") for d in helper_diffs)

        if base_is_ph_cfg and is_shifted:
            shifted_config_audit.append({
                "cid": cid,
                "base_name": rec["cname"],
                "base_param_count": len(base_pid_set),
                "param_conflicts_with_base": param_conflicts,
                "diffs": helper_diffs,
                "resolution": "pending",
            })

        # 1. Config name promotion (only if base is group_NNNN)
        if base_is_ph_cfg:
            cands: List[Tuple[str, str]] = []  # (source_id, name)
            for h in helpers:
                hid = h["meta"]["id"]
                hrec = h["by_cid"].get(cid)
                if not hrec:
                    continue
                if is_valid_real_name(hrec["cname"], is_config=True):
                    cands.append((hid, hrec["cname"]))
            unique_names = sorted({n for _, n in cands})
            if not cands:
                unresolved_configs.append({"cid": cid, "base_name": rec["cname"], "reason": "no_valid_candidate"})
                if is_shifted:
                    shifted_config_audit[-1]["resolution"] = "unresolved_no_candidate"
            elif len(unique_names) > 1:
                rejected_configs.append({"cid": cid, "base_name": rec["cname"], "reason": "helper_disagreement", "candidates": cands})
                if is_shifted:
                    shifted_config_audit[-1]["resolution"] = "rejected_disagreement"
            else:
                chosen_name = unique_names[0]
                chosen_src = cands[0][0]
                # Extra guard if shifted or conflicting real params exist
                if param_conflicts:
                    rejected_configs.append({
                        "cid": cid,
                        "base_name": rec["cname"],
                        "candidate": chosen_name,
                        "reason": "base_param_name_conflict",
                        "conflicts": param_conflicts,
                    })
                    if is_shifted:
                        shifted_config_audit[-1]["resolution"] = "rejected_param_conflict"
                elif is_shifted and len(cands) < 2:
                    rejected_configs.append({
                        "cid": cid,
                        "base_name": rec["cname"],
                        "candidate": chosen_name,
                        "reason": "shifted_config_single_source_only",
                    })
                    shifted_config_audit[-1]["resolution"] = "rejected_single_source_shifted"
                elif chosen_name in existing_real_cnames and existing_real_cnames[chosen_name] != cid:
                    rejected_configs.append({
                        "cid": cid,
                        "base_name": rec["cname"],
                        "candidate": chosen_name,
                        "reason": f"duplicate_config_name_with_{existing_real_cnames[chosen_name]}",
                    })
                    if is_shifted:
                        shifted_config_audit[-1]["resolution"] = "rejected_duplicate_name"
                else:
                    old_name = rec["cname"]
                    rec["cname"] = chosen_name
                    existing_real_cnames[chosen_name] = cid
                    promoted_configs.append({
                        "cid": cid,
                        "from": old_name,
                        "to": chosen_name,
                        "source": chosen_src,
                        "confirming_sources": [s for s, _ in cands],
                        "shifted_param_set": is_shifted,
                    })
                    if is_shifted:
                        shifted_config_audit[-1]["resolution"] = f"promoted:{chosen_name} (confirmed_by={len(cands)})"

        # 2. Param name promotion (only for param_NN)
        for pid in base_ph_pids:
            old_pname = rec["params"][pid]
            cands = []
            for h in helpers:
                hid = h["meta"]["id"]
                hrec = h["by_cid"].get(cid)
                if not hrec or pid not in hrec["params"]:
                    continue
                cand_name = hrec["params"][pid]
                if is_valid_real_name(cand_name, is_config=False):
                    cands.append((hid, cand_name))
            unique_pnames = sorted({n for _, n in cands})
            if not cands:
                unresolved_params.append({"cid": cid, "pid": pid, "base_name": old_pname, "reason": "no_valid_candidate"})
                continue
            if len(unique_pnames) > 1:
                rejected_params.append({"cid": cid, "pid": pid, "base_name": old_pname, "reason": "helper_disagreement", "candidates": cands})
                continue
            chosen_pname = unique_pnames[0]
            chosen_src = cands[0][0]
            if param_conflicts:
                rejected_params.append({"cid": cid, "pid": pid, "base_name": old_pname, "candidate": chosen_pname, "reason": "config_has_base_param_conflict"})
                continue
            if is_shifted and len(cands) < 2:
                rejected_params.append({"cid": cid, "pid": pid, "base_name": old_pname, "candidate": chosen_pname, "reason": "shifted_config_single_source_only"})
                continue
            rec["params"][pid] = chosen_pname
            promoted_params.append({
                "cid": cid,
                "config_name": rec["cname"],
                "pid": pid,
                "from": old_pname,
                "to": chosen_pname,
                "source": chosen_src,
                "confirming_sources": [s for s, _ in cands],
                "shifted_param_set": is_shifted,
            })

    # Serialize & re-validate final JSONArray from scratch
    out_bytes = serialize_mapping(ordered)
    _, _, final_stats = parse_mapping_array(out_bytes, "final_output")
    out_sha = sha256_bytes(out_bytes)

    # Extra hard assertions
    assert final_stats["configs"] == base_stats["configs"], "Config count mismatch!"
    assert final_stats["params"] == base_stats["params"], "Param count mismatch!"
    assert final_stats["bad_fmt"] == 0 and final_stats["dup_cid"] == 0 and final_stats["dup_pid"] == 0

    with open(out_map_path, "wb") as f:
        f.write(out_bytes)

    # Source breakdown
    cfg_by_src: Dict[str, int] = {}
    for p in promoted_configs:
        cfg_by_src[p["source"]] = cfg_by_src.get(p["source"], 0) + 1
    prm_by_src: Dict[str, int] = {}
    for p in promoted_params:
        prm_by_src[p["source"]] = prm_by_src.get(p["source"], 0) + 1

    report = {
        "schema_version": 1,
        "target_instagram_version": BASE_SOURCE["version"],
        "output_file": out_map_path,
        "output_size_bytes": len(out_bytes),
        "output_sha256": out_sha,
        "compatible_with": "venista.app.managers.OverridesManager.parseMappingFile(JSONArray)",
        "recommended_flags_merged": False,
        "base_source": {**BASE_SOURCE, "size_bytes": len(base_bytes), "sha256": base_sha, "stats": base_stats},
        "helper_sources": [
            {**h["meta"], "size_bytes": h["size"], "sha256": h["sha256"], "stats": h["stats"]}
            for h in helpers
        ],
        "final_stats": final_stats,
        "summary": {
            "promoted_configs_count": len(promoted_configs),
            "promoted_configs_by_source": cfg_by_src,
            "promoted_params_count": len(promoted_params),
            "promoted_params_by_source": prm_by_src,
            "shifted_placeholder_configs_count": len(shifted_config_audit),
            "rejected_configs_count": len(rejected_configs),
            "rejected_params_count": len(rejected_params),
            "unresolved_configs_count": len(unresolved_configs),
            "unresolved_params_count": len(unresolved_params),
        },
        "shifted_config_audit": shifted_config_audit,
        "rejected_configs": rejected_configs,
        "rejected_params": rejected_params,
        "unresolved_configs": unresolved_configs,
        "unresolved_params": unresolved_params,
        "promoted_configs": promoted_configs,
        "promoted_params": promoted_params,
    }
    with open(out_report_path, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)
        f.write("\n")

    print("\n=== MERGE SUMMARY ===")
    print(f"Output: {out_map_path} ({len(out_bytes)} B, sha256={out_sha})")
    print(f"Configs: {final_stats['configs']} (placeholders: {base_stats['placeholder_configs']} -> {final_stats['placeholder_configs']})")
    print(f"Params:  {final_stats['params']} (placeholders: {base_stats['placeholder_params']} -> {final_stats['placeholder_params']})")
    print(f"Promoted configs: {len(promoted_configs)} | Promoted params: {len(promoted_params)}")
    print(f"Shifted placeholder configs audited: {len(shifted_config_audit)}")
    print(f"Rejected: configs={len(rejected_configs)}, params={len(rejected_params)}")
    print(f"Unresolved: configs={len(unresolved_configs)}, params={len(unresolved_params)}")
    print(f"Report: {out_report_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
