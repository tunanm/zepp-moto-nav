import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, rmSync } from 'node:fs'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { buildSync } from 'esbuild'

const { resolveBinary } = createRequire(import.meta.url)('@zeppos/qjsc')
const root = fileURLToPath(new URL('..', import.meta.url))

// `zeus preview` không rút gọn mã như `zeus build`, nên cú pháp quá mới chỉ lộ ra ở preview.
// Ví dụ: zml 0.0.50 có class field tên `set`, qjsc báo "invalid property name".
for (const entry of ['app.js', 'page/index.js', 'app-side/index.js']) {
  test(`qjsc biên dịch được ${entry} khi chưa rút gọn`, () => {
    const dir = mkdtempSync(join(tmpdir(), 'qjsc-'))
    try {
      buildSync({
        absWorkingDir: root,
        entryPoints: [entry],
        bundle: true,
        external: ['@zos/*'],
        format: 'cjs',
        outfile: join(dir, 'out.js'),
        logLevel: 'error',
      })
      const run = spawnSync(resolveBinary(), ['-b', '-o', 'out.bin', 'out.js'], { cwd: dir, encoding: 'utf8' })
      assert.equal(run.status, 0, run.stderr)
    } finally {
      rmSync(dir, { recursive: true, force: true })
    }
  })
}
