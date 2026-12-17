// A private, short-lived token is used only with this emulator and local provider.
import { execFileSync, spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { createGateway } from '../server/app.mjs'
import { provider } from '../server/providers.mjs'
const device = process.argv[2] || 'emulator-5582'
const model = process.argv[3] || 'qwen2.5:7b'
if (!/^emulator-\d+$/.test(device)) throw Error('Use an isolated emulator')
const pair = process.argv.includes('--pair')
const target = 'tcp:18787'
const adb = (...args) => execFileSync('adb', ['-s', device, ...args], { encoding: 'utf8' })
if (adb('reverse', '--list').includes(target)) throw Error('Test port already forwarded')
const token = randomBytes(24).toString('hex')
let tracked = 0
const local = provider({ STUDY_PROVIDER: 'ollama', OLLAMA_MODEL: model })
const serve = createGateway({
  token,
  ask: async (q, signal) => {
    const result = await local(q, signal)
    tracked++
    console.log(
      'Synthetic fixture:',
      result.provider,
      result.answer,
      result.citations.join(','),
      result.next,
      result.reference,
    )
    return result
  },
})
await new Promise((resolve, reject) =>
  serve.once('error', reject).listen(18787, '127.0.0.1', resolve),
)
try {
  adb('reverse', target, target)
  const p = spawn(
    'adb',
    [
      '-s',
      device,
      'shell',
      'am',
      'instrument',
      '-w',
      '-r',
      '-e',
      'localTestKey',
      token,
      '-e',
      'transferFixture',
      String(pair),
      '-e',
      'class',
      'cn.shiwen.study.DeviceChecks#modelConnection',
      'cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner',
    ],
    { windowsHide: true, timeout: 200000 },
  )
  let out = ''
  p.stdout.on('data', (b) => {
    out += b.toString()
  })
  const status = await new Promise((resolve, reject) => {
    p.on('error', reject)
    p.on('exit', resolve)
  })
  if (status !== 0 || !/OK \(1 test\)/.test(out) || tracked !== (pair ? 2 : 1)) {
    console.error(
      'Local AI test failed',
      out
        .replaceAll(token, '***')
        .split('\n')
        .filter((x) => x.includes('stack=') || x.includes('Caused by:'))
        .slice(0, 3),
    )
    process.exitCode = 1
  } else console.info('Android -> gateway -> Ollama round trip passed')
} finally {
  serve.close()
  adb('reverse', '--remove', target)
}
