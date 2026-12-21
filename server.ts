import { execFile } from 'child_process';
import crypto from 'crypto';
import express, { type Request, type Response } from 'express';
import fs from 'fs';
import multer from 'multer';
import path from 'path';
import { fileURLToPath } from 'url';
import { promisify } from 'util';

const execFileAsync = promisify(execFile);

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);
const WORK_ROOT = path.resolve(__dirname, 'safsata_csrc_work');
const UPLOADS_DIR = path.join(WORK_ROOT, 'uploads');
const RUNS_DIR = path.join(WORK_ROOT, 'runs');
const PATCHER_JAR = path.join(WORK_ROOT, 'ifl-patcher.jar');
const JAVA_BIN = fs.existsSync('/tmp/jdk21/bin/java') ? '/tmp/jdk21/bin/java' : 'java';

const ALLOWED_DOWNLOADS = new Set([
  'ifl_sources.zip',
  'ifl_resources.zip',
  'ifl_data.xml',
  'safsata_csrc_bundle.zip',
]);

fs.mkdirSync(UPLOADS_DIR, { recursive: true });
fs.mkdirSync(RUNS_DIR, { recursive: true });

interface ExtractedFileMeta {
  name: string;
  sizeBytes: number;
  sha256: string;
  valid: boolean;
  details: string;
  downloadUrl: string;
}

interface CsrcJobResult {
  jobId: string;
  createdAt: string;
  uploadedName: string;
  apkName: string;
  apkSizeBytes: number;
  files: ExtractedFileMeta[];
  bundleUrl: string;
  bundleSizeBytes: number;
  patcherLog: string;
  markerChecks: { name: string; found: boolean }[];
}

function isValidJobId(id: string): boolean {
  return /^[a-f0-9]{16}$/.test(id);
}

function sha256File(filePath: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => hash.update(chunk));
    stream.on('end', () => resolve(hash.digest('hex')));
    stream.on('error', reject);
  });
}

async function checkJava(): Promise<{ ok: boolean; version: string }> {
  try {
    const { stdout, stderr } = await execFileAsync(JAVA_BIN, ['-version'], { timeout: 8000 });
    const text = (stderr || stdout || '').trim().split('\n')[0] || '';
    return { ok: true, version: text };
  } catch (err) {
    return { ok: false, version: err instanceof Error ? err.message : String(err) };
  }
}

function getLatestJob(): CsrcJobResult | null {
  try {
    const entries = fs
      .readdirSync(RUNS_DIR)
      .filter((n) => isValidJobId(n))
      .map((n) => {
        const resPath = path.join(RUNS_DIR, n, 'result.json');
        if (!fs.existsSync(resPath)) return null;
        return { mtime: fs.statSync(resPath).mtimeMs, resPath };
      })
      .filter((x): x is { mtime: number; resPath: string } => x !== null)
      .sort((a, b) => b.mtime - a.mtime);
    if (entries.length === 0) return null;
    return JSON.parse(fs.readFileSync(entries[0].resPath, 'utf8')) as CsrcJobResult;
  } catch {
    return null;
  }
}

const upload = multer({
  dest: UPLOADS_DIR,
  limits: {
    fileSize: 80 * 1024 * 1024, // 80 MB max
  },
  fileFilter: (_req, file, cb) => {
    const ext = path.extname(file.originalname || '').toLowerCase();
    if (ext === '.zip' || ext === '.apk') {
      cb(null, true);
    } else {
      cb(new Error('Only .zip or .apk files are accepted.'));
    }
  },
});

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
    # Prefer intermediate SAFSATA payload APK if present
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

const PY_VERIFY_AND_BUNDLE = `
import json, os, sys, zipfile, xml.etree.ElementTree as ET
out_dir, bundle_path = sys.argv[1], sys.argv[2]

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
                joined = "\\n".join(names)
                for m in ("AppInit", "ifl_a_menu", "ifl_a_look", "VoiceBridge", "InstagramThemeEngine"):
                    res["markers"].append({"name": m, "found": m in joined})
    else:
        tree = ET.parse(p)
        root = tree.getroot()
        res["files"][name] = {"valid": True, "details": f"Valid XML (<{root.tag}>, {len(list(root))} children)"}

with zipfile.ZipFile(bundle_path, 'w', compression=zipfile.ZIP_DEFLATED) as bz:
    for name in ("ifl_sources.zip", "ifl_resources.zip", "ifl_data.xml"):
        bz.write(os.path.join(out_dir, name), arcname=name)

print(json.dumps(res))
`;

async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json());

  // Readiness check
  app.get('/api/csrc/status', async (_req: Request, res: Response) => {
    const java = await checkJava();
    const jarExists = fs.existsSync(PATCHER_JAR);
    const jarSize = jarExists ? fs.statSync(PATCHER_JAR).size : 0;
    res.json({
      ready: java.ok && jarExists,
      java,
      patcher: {
        exists: jarExists,
        version: '4.7.0',
        sizeBytes: jarSize,
      },
      latestJob: getLatestJob(),
    });
  });

  // Upload ZIP/APK and run real `ifl-patcher.jar csrc`
  app.post('/api/csrc/extract', (req: Request, res: Response) => {
    upload.single('payload')(req, res, async (uploadErr: unknown) => {
      if (uploadErr) {
        const msg = uploadErr instanceof Error ? uploadErr.message : String(uploadErr);
        res.status(400).json({ ok: false, error: msg });
        return;
      }

      const file = req.file;
      if (!file) {
        res.status(400).json({ ok: false, error: 'No file uploaded.' });
        return;
      }

      const jobId = crypto.randomBytes(8).toString('hex');
      const jobDir = path.join(RUNS_DIR, jobId);
      const outDir = path.join(jobDir, 'extracted');
      const apkPath = path.join(jobDir, 'safsata_payload.apk');
      fs.mkdirSync(outDir, { recursive: true });

      try {
        const java = await checkJava();
        if (!java.ok) {
          throw new Error(`Java 21 is not available: ${java.version}`);
        }
        if (!fs.existsSync(PATCHER_JAR)) {
          throw new Error('ifl-patcher.jar (v4.7.0) is missing from safsata_csrc_work/.');
        }

        const origName = path.basename(file.originalname || 'payload.zip');
        const ext = path.extname(origName).toLowerCase();
        let apkName = origName;

        if (ext === '.zip') {
          const { stdout } = await execFileAsync('python3', ['-c', PY_EXTRACT_APK, file.path, apkPath], {
            timeout: 60000,
          });
          apkName = stdout.trim() || origName;
        } else {
          fs.copyFileSync(file.path, apkPath);
        }

        const apkSizeBytes = fs.statSync(apkPath).size;
        if (apkSizeBytes < 1024) {
          throw new Error('Extracted APK file is unexpectedly small or empty.');
        }

        // Verify APK itself is a valid zip containing classes.dex & AndroidManifest.xml
        await execFileAsync(
          'python3',
          [
            '-c',
            `import sys, zipfile
with zipfile.ZipFile(sys.argv[1], 'r') as z:
    bad = z.testzip()
    if bad is not None: raise SystemExit(f"Corrupt APK entry: {bad}")
    names = set(z.namelist())
    if "AndroidManifest.xml" not in names: raise SystemExit("Uploaded APK is missing AndroidManifest.xml")
    if not any(n.endswith(".dex") for n in names): raise SystemExit("Uploaded APK contains no .dex files")`,
            apkPath,
          ],
          { timeout: 30000 },
        );

        // Execute real `java -jar ifl-patcher.jar csrc safsata_payload.apk`
        const { stdout: pOut, stderr: pErr } = await execFileAsync(
          JAVA_BIN,
          ['-jar', PATCHER_JAR, 'csrc', 'safsata_payload.apk'],
          {
            cwd: jobDir,
            timeout: 180000,
            maxBuffer: 8 * 1024 * 1024,
          },
        );
        const patcherLog = `${pOut || ''}\n${pErr || ''}`.trim();

        const tempDir = path.join(jobDir, 'safsata_payload_temp');
        if (!fs.existsSync(tempDir)) {
          throw new Error(
            `csrc did not create safsata_payload_temp/. Patcher output:\n${patcherLog.slice(-1500)}`,
          );
        }

        // Copy the 3 extracted files into clean outDir
        for (const fName of ['ifl_sources.zip', 'ifl_resources.zip', 'ifl_data.xml']) {
          const src = path.join(tempDir, fName);
          if (!fs.existsSync(src)) {
            throw new Error(
              `Missing ${fName} after csrc. Patcher output:\n${patcherLog.slice(-1500)}`,
            );
          }
          fs.copyFileSync(src, path.join(outDir, fName));
        }

        const bundlePath = path.join(outDir, 'safsata_csrc_bundle.zip');
        const { stdout: verifyRaw } = await execFileAsync(
          'python3',
          ['-c', PY_VERIFY_AND_BUNDLE, outDir, bundlePath],
          { timeout: 60000 },
        );
        const verifyData = JSON.parse(verifyRaw) as {
          files: Record<string, { valid: boolean; details: string }>;
          markers: { name: string; found: boolean }[];
        };

        const filesMeta: ExtractedFileMeta[] = [];
        for (const fName of ['ifl_sources.zip', 'ifl_resources.zip', 'ifl_data.xml']) {
          const full = path.join(outDir, fName);
          const stat = fs.statSync(full);
          const hash = await sha256File(full);
          filesMeta.push({
            name: fName,
            sizeBytes: stat.size,
            sha256: hash,
            valid: verifyData.files[fName]?.valid ?? false,
            details: verifyData.files[fName]?.details ?? '',
            downloadUrl: `/api/csrc/download/${jobId}/${fName}`,
          });
        }

        const result: CsrcJobResult = {
          jobId,
          createdAt: new Date().toISOString(),
          uploadedName: origName,
          apkName,
          apkSizeBytes,
          files: filesMeta,
          bundleUrl: `/api/csrc/download/${jobId}/safsata_csrc_bundle.zip`,
          bundleSizeBytes: fs.statSync(bundlePath).size,
          patcherLog: patcherLog.slice(-2500),
          markerChecks: verifyData.markers,
        };

        fs.writeFileSync(path.join(jobDir, 'result.json'), JSON.stringify(result, null, 2), 'utf8');
        res.json({ ok: true, result });
      } catch (err) {
        const message = err instanceof Error ? err.message : String(err);
        res.status(500).json({ ok: false, error: message });
      } finally {
        try {
          if (fs.existsSync(file.path)) fs.unlinkSync(file.path);
        } catch {
          // ignore cleanup failure
        }
      }
    });
  });

  // Safe direct download endpoint for Android phones
  app.get('/api/csrc/download/:jobId/:filename', (req: Request, res: Response) => {
    const jobId = String(req.params.jobId || '');
    const filename = String(req.params.filename || '');
    if (!isValidJobId(jobId) || !ALLOWED_DOWNLOADS.has(filename)) {
      res.status(400).json({ ok: false, error: 'Invalid download request.' });
      return;
    }
    const target = path.join(RUNS_DIR, jobId, 'extracted', filename);
    if (!fs.existsSync(target)) {
      res.status(404).json({ ok: false, error: 'File not found.' });
      return;
    }
    res.setHeader('Content-Disposition', `attachment; filename="${filename}"`);
    res.setHeader(
      'Content-Type',
      filename.endsWith('.xml') ? 'application/xml; charset=utf-8' : 'application/zip',
    );
    res.sendFile(target);
  });

  if (process.env.NODE_ENV === 'production') {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`SAFSATA server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
