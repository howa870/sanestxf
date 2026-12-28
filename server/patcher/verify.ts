import { execFile } from 'child_process';
import crypto from 'crypto';
import fs from 'fs';
import path from 'path';
import { promisify } from 'util';
import type { PatcherMarkerCheck } from './types';

export const execFileAsync = promisify(execFile);

export const ALLOWED_DOWNLOADS = new Set([
  'ifl_sources.zip',
  'ifl_resources.zip',
  'ifl_data.xml',
  'safsata_csrc_bundle.zip',
  'safsata_payload.apk',
  'patcher.log',
  'manifest.json',
]);

export const SAFSATA_MARKERS = [
  'app/utils/AppInit.smali',
  'app/activity/ifl_a_menu.smali',
  'app/activity/ifl_a_hidden_chats.smali',
  'app/voice/VoiceBridge.smali',
  'app/ui/InstagramThemeEngine.smali',
  'app/ui/MenuView.smali',
  'app/sec/LocalCrypto.smali',
  'app/features/HiddenChats.smali',
  'app/utils/SignatureGuard.smali',
  'app/utils/IntegrityGuard.smali',
  'app/utils/AdminUser.smali',
  'app/api/requests/admin/AdminLogin.smali',
] as const;

export function isValidJobId(id: string): boolean {
  return /^[a-f0-9]{16}$/.test(id);
}

export function isValidRepo(repo: string): boolean {
  return /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(repo);
}

export function isValidBranch(branch: string): boolean {
  return /^[A-Za-z0-9._/-]{1,100}$/.test(branch) && !branch.includes('..');
}

export function isValidWorkflowFile(file: string): boolean {
  return /^[A-Za-z0-9_.-]+\.ya?ml$/.test(file);
}

export function isValidPatcherTag(tag: string): boolean {
  return tag === 'latest' || /^v\d+\.\d+\.\d+(-[A-Za-z0-9.]+)?$/.test(tag);
}

export function isValidStagingTag(tag: string): boolean {
  return /^safsata-staging-[a-f0-9]{16}$/.test(tag);
}

export function isValidArtifactName(filename: string): boolean {
  return ALLOWED_DOWNLOADS.has(filename);
}

export function safeResolveUnder(baseDir: string, ...segments: string[]): string {
  const resolvedBase = path.resolve(baseDir);
  const resolvedTarget = path.resolve(resolvedBase, ...segments);
  if (resolvedTarget !== resolvedBase && !resolvedTarget.startsWith(resolvedBase + path.sep)) {
    throw new Error('Invalid file path outside allowed workspace directory.');
  }
  return resolvedTarget;
}

export function sha256File(filePath: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex')));
    stream.on('error', reject);
  });
}

export function contentTypeForArtifact(filename: string): string {
  if (filename.endsWith('.xml')) return 'application/xml; charset=utf-8';
  if (filename.endsWith('.json')) return 'application/json; charset=utf-8';
  if (filename.endsWith('.log')) return 'text/plain; charset=utf-8';
  if (filename.endsWith('.apk')) return 'application/vnd.android.package-archive';
  return 'application/zip';
}

const PY_EXTRACT_APK = `
import os, sys, zipfile
zip_path, out_apk = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(zip_path, 'r') as z:
    bad = z.testzip()
    if bad is not None:
        raise SystemExit(f"Corrupt ZIP entry: {bad}")
    apks = [n for n in z.namelist() if n.lower().endswith('.apk') and not n.endswith('/')]
    if not apks:
        raise SystemExit("No .apk file found inside the uploaded ZIP archive.")
    apks.sort(key=lambda n: (0 if 'ifl-app' in os.path.basename(n).lower() else 1, len(n)))
    chosen = apks[0]
    norm = os.path.normpath(chosen)
    if norm.startswith('..') or os.path.isabs(norm):
        raise SystemExit(f"Unsafe APK path in ZIP: {chosen}")
    with z.open(chosen, 'r') as src, open(out_apk, 'wb') as dst:
        while True:
            chunk = src.read(65536)
            if not chunk:
                break
            dst.write(chunk)
    print(os.path.basename(chosen))
`;

const PY_VALIDATE_APK = `
import os, sys, zipfile
apk = sys.argv[1]
if not os.path.isfile(apk) or os.path.getsize(apk) < 1024:
    raise SystemExit("APK file is empty or unexpectedly small.")
with zipfile.ZipFile(apk, 'r') as z:
    bad = z.testzip()
    if bad is not None:
        raise SystemExit(f"Corrupt APK entry: {bad}")
    names = set(z.namelist())
    if "AndroidManifest.xml" not in names:
        raise SystemExit("Uploaded APK is missing AndroidManifest.xml")
    if not any(n.endswith(".dex") for n in names):
        raise SystemExit("Uploaded APK contains no .dex files")
`;

const PY_EXTRACT_ARTIFACT_ZIP = `
import os, shutil, sys, zipfile
zip_path, dest_dir = sys.argv[1], sys.argv[2]
allowed = set(sys.argv[3:])
os.makedirs(dest_dir, exist_ok=True)
with zipfile.ZipFile(zip_path, 'r') as z:
    bad = z.testzip()
    if bad is not None:
        raise SystemExit(f"Corrupt artifact archive entry: {bad}")
    for info in z.infolist():
        if info.is_dir():
            continue
        base = os.path.basename(info.filename)
        if base in allowed:
            target = os.path.join(dest_dir, base)
            with z.open(info, 'r') as src, open(target, 'wb') as dst:
                shutil.copyfileobj(src, dst)
`;

const PY_VERIFY_AND_BUNDLE = `
import json, os, sys, zipfile, xml.etree.ElementTree as ET
out_dir, bundle_path, create_bundle = sys.argv[1], sys.argv[2], sys.argv[3] == "1"
markers_list = sys.argv[4:]

res = {"files": {}, "markers": []}

for name in ("ifl_sources.zip", "ifl_resources.zip", "ifl_data.xml"):
    p = os.path.join(out_dir, name)
    if not os.path.isfile(p):
        raise SystemExit(f"Missing expected output file: {name}")
    sz = os.path.getsize(p)
    if sz <= 0:
        raise SystemExit(f"Output file is empty: {name}")
    if name.endswith(".zip"):
        with zipfile.ZipFile(p, 'r') as z:
            bad = z.testzip()
            if bad is not None:
                raise SystemExit(f"Corrupt entry in {name}: {bad}")
            names = z.namelist()
            res["files"][name] = {"valid": True, "details": f"{len(names)} entries"}
            if name == "ifl_sources.zip":
                name_set = set(names)
                smali_names = [n for n in names if n.endswith(".smali")]
                bad_paths = [n for n in smali_names if not n.startswith("app/")]
                res["markers"].append({"name": "paths.strictlyUnderApp", "found": len(bad_paths) == 0})
                for m in markers_list:
                    res["markers"].append({"name": m, "found": m in name_set})
                if "app/sec/LocalCrypto.smali" in name_set:
                    lc = z.read("app/sec/LocalCrypto.smali")
                    res["markers"].append({
                        "name": "LocalCrypto.hardened",
                        "found": (
                            b"enc:v3:" in lc
                            and b"getExistingKey(Ljava/lang/String;)Ljavax/crypto/SecretKey;" in lc
                            and b"inspectKeyStatus(Ljava/lang/String;)Lvenista/app/sec/LocalCrypto$KeyStatus;" in lc
                            and b"isEncryptedV3(Ljava/lang/String;)Z" in lc
                        ),
                    })
                else:
                    res["markers"].append({"name": "LocalCrypto.hardened", "found": False})
                if "app/features/HiddenChats.smali" in name_set:
                    hc = z.read("app/features/HiddenChats.smali")
                    res["markers"].append({"name": "HiddenChats.noDefaultCode", "found": b"DEFAULT_CODE" not in hc})
                    res["markers"].append({"name": "HiddenChats.boolHideSignature", "found": b"hide(Landroid/content/Context;Ljava/lang/String;)Z" in hc})
                    res["markers"].append({
                        "name": "HiddenChats.hardenedMethods",
                        "found": (
                            b"mutateNames(Landroid/content/Context;Lvenista/app/features/HiddenChats$NamesMutator;)Z" in hc
                            and b"retryDecryptNames(Landroid/content/Context;)Z" in hc
                            and b"warmNamesAsync(Landroid/content/Context;)V" in hc
                            and b"lock_boot_count" in hc
                            and b"Lvenista/app/sec/LocalCrypto;->isEncryptedV3(Ljava/lang/String;)Z" in hc
                        ),
                    })
                else:
                    res["markers"].append({"name": "HiddenChats.noDefaultCode", "found": False})
                    res["markers"].append({"name": "HiddenChats.boolHideSignature", "found": False})
                    res["markers"].append({"name": "HiddenChats.hardenedMethods", "found": False})
                if "app/utils/AppInit.smali" in name_set:
                    ai = z.read("app/utils/AppInit.smali")
                    res["markers"].append({
                        "name": "AppInit.hardenedCalls",
                        "found": (
                            b"Lvenista/app/utils/SignatureGuard;->check(Landroid/content/Context;)V" in ai
                            and b"Lvenista/app/utils/IntegrityGuard;->check(Landroid/content/Context;)V" in ai
                            and b"Lvenista/app/features/HiddenChats;->warmNamesAsync(Landroid/content/Context;)V" in ai
                        ),
                    })
                else:
                    res["markers"].append({"name": "AppInit.hardenedCalls", "found": False})
                if "app/ui/MenuView.smali" in name_set:
                    mv = z.read("app/ui/MenuView.smali")
                    res["markers"].append({"name": "MenuView.floatTextSignature", "found": b"text(Ljava/lang/String;FIZ)Landroid/widget/TextView;" in mv})
                else:
                    res["markers"].append({"name": "MenuView.floatTextSignature", "found": False})
                if "app/utils/AdminUser.smali" in name_set:
                    au = z.read("app/utils/AdminUser.smali")
                    res["markers"].append({"name": "AdminUser.loginSecure", "found": b"Lvenista/app/sec/LocalCrypto;" in au and b"loginSecure(Landroid/app/Activity;Ljava/lang/String;Ljava/lang/String;)Z" in au})
                else:
                    res["markers"].append({"name": "AdminUser.loginSecure", "found": False})
                if "app/api/requests/admin/AdminLogin.smali" in name_set:
                    al = z.read("app/api/requests/admin/AdminLogin.smali")
                    res["markers"].append({"name": "AdminLogin.hardenedWarning", "found": b"Lvenista/app/utils/AdminUser;->loginSecure(Landroid/app/Activity;Ljava/lang/String;Ljava/lang/String;)Z" in al and b"Security Warning" in al})
                else:
                    res["markers"].append({"name": "AdminLogin.hardenedWarning", "found": False})
                if "app/activity/ifl_a_hidden_chats.smali" in name_set:
                    hca = z.read("app/activity/ifl_a_hidden_chats.smali")
                    res["markers"].append({
                        "name": "ifl_a_hidden_chats.hardened",
                        "found": (
                            b"Lvenista/app/utils/SignatureGuard;->verifyOrDie(Landroid/content/Context;Ljava/lang/String;)Z" in hca
                            and b"Lvenista/app/utils/IntegrityGuard;->verifyOrDie(Landroid/content/Context;Ljava/lang/String;)Z" in hca
                            and b"IflHiddenRetry" in hca
                        ),
                    })
                else:
                    res["markers"].append({"name": "ifl_a_hidden_chats.hardened", "found": False})
    else:
        tree = ET.parse(p)
        root = tree.getroot()
        res["files"][name] = {"valid": True, "details": f"Valid XML (<{root.tag}>, {len(list(root))} children)"}

if create_bundle:
    with zipfile.ZipFile(bundle_path, 'w', compression=zipfile.ZIP_DEFLATED) as bz:
        for name in ("ifl_sources.zip", "ifl_resources.zip", "ifl_data.xml"):
            bz.write(os.path.join(out_dir, name), arcname=name)

print(json.dumps(res))
`;

export async function extractAndValidateApk(
  uploadedPath: string,
  originalExt: string,
  outApkPath: string,
): Promise<{ apkName: string; apkSizeBytes: number }> {
  const ext = originalExt.toLowerCase();
  let apkName = path.basename(uploadedPath);
  if (ext === '.zip') {
    const { stdout } = await execFileAsync('python3', ['-c', PY_EXTRACT_APK, uploadedPath, outApkPath], {
      timeout: 60000,
    });
    apkName = stdout.trim() || apkName;
  } else if (ext === '.apk') {
    fs.copyFileSync(uploadedPath, outApkPath);
  } else {
    throw new Error('Only .zip or .apk files are accepted.');
  }

  await execFileAsync('python3', ['-c', PY_VALIDATE_APK, outApkPath], {
    timeout: 30000,
  });

  return {
    apkName,
    apkSizeBytes: fs.statSync(outApkPath).size,
  };
}

export async function extractAllowlistedArtifactZip(
  zipPath: string,
  destDir: string,
): Promise<void> {
  await execFileAsync(
    'python3',
    ['-c', PY_EXTRACT_ARTIFACT_ZIP, zipPath, destDir, ...Array.from(ALLOWED_DOWNLOADS)],
    { timeout: 60000 },
  );
}

export interface VerifiedCsrcResult {
  files: { name: string; valid: boolean; details: string; sizeBytes: number; sha256: string }[];
  markers: PatcherMarkerCheck[];
  bundleSizeBytes: number;
}

export async function verifyAndBundleCsrcDir(
  outDir: string,
  createBundleIfMissing = true,
): Promise<VerifiedCsrcResult> {
  const bundlePath = path.join(outDir, 'safsata_csrc_bundle.zip');
  const shouldBuildBundle = createBundleIfMissing && !fs.existsSync(bundlePath);

  const { stdout } = await execFileAsync(
    'python3',
    ['-c', PY_VERIFY_AND_BUNDLE, outDir, bundlePath, shouldBuildBundle ? '1' : '0', ...SAFSATA_MARKERS],
    { timeout: 60000 },
  );

  const parsed = JSON.parse(stdout) as {
    files: Record<string, { valid: boolean; details: string }>;
    markers: PatcherMarkerCheck[];
  };

  const files: VerifiedCsrcResult['files'] = [];
  for (const name of ['ifl_sources.zip', 'ifl_resources.zip', 'ifl_data.xml']) {
    const full = path.join(outDir, name);
    const stat = fs.statSync(full);
    const hash = await sha256File(full);
    files.push({
      name,
      valid: parsed.files[name]?.valid ?? false,
      details: parsed.files[name]?.details ?? '',
      sizeBytes: stat.size,
      sha256: hash,
    });
  }

  return {
    files,
    markers: parsed.markers,
    bundleSizeBytes: fs.existsSync(bundlePath) ? fs.statSync(bundlePath).size : 0,
  };
}
