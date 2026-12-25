import { useState, useRef, useEffect } from 'react'
import { Download, FileUp, BookOpen, Activity, ArrowRight, CloudDownload, Link } from 'lucide-react'
import { Title, Input, Banner, Modal, useApp, download, Spinner, errorText } from './ui.tsx'
import { day } from './model.ts'
import { Trust } from './trust.tsx'
import { PhoneImport } from './phone-import.tsx'
import { pack, unpack, mergeArchive, type Archive } from './backup.ts'
import { ModelLink } from './model-link.tsx'
import { validateServer } from './service.ts'
function Offline() {
  const [msg, text] = useState(''),
    [working, busy] = useState(false)
  const ticket = useRef(0)
  const [ready, complete] = useState(false)
  const [reading, read] = useState(false)
  const [upgrade, promptUpgrade] = useState(false)
  async function send(data: 'offline' | 'reading' | 'status') {
    if (!import.meta.env.PROD || !('serviceWorker' in navigator)) {
      text('当前为开发预览或浏览器不支持离线包。请使用已发布的 HTTPS 版。')
      return
    }
    const current = ++ticket.current
    if (data !== 'status') {
      busy(true)
      text('正在准备离线文件…')
    }
    try {
      const registration = await Promise.race([
        navigator.serviceWorker.ready,
        new Promise<never>((_, no) => setTimeout(no, 12000)),
      ])
      if (current !== ticket.current) return
      if (!registration.active) throw Error()
      const channel = new MessageChannel()
      const timer = window.setTimeout(() => {
        channel.port1.close()
        if (current !== ticket.current) return
        busy(false)
        text('请求超时，可稍后重试。已保存资料不受影响。')
      }, 180000)
      channel.port1.onmessage = (e) => {
        if (current !== ticket.current) {
          window.clearTimeout(timer)
          channel.port1.close()
          return
        }
        if (typeof e.data.progress === 'number') {
          text('正在准备离线文件 · ' + e.data.progress + '%')
          return
        }
        window.clearTimeout(timer)
        busy(false)
        channel.port1.close()
        complete(!!e.data.ready)
        read(!!e.data.reading)
        text(
          e.data.failed
            ? '部分资源未缓存。已保存下载进度，请检查网络与空间后重试。'
            : e.data.ready
              ? '当前版本的页面、OCR 和 PDF 资源已存到本浏览器。普通话转写也可离线使用。'
              : e.data.reading
                ? '识字与阅读已就绪。普通话转写还缺 ' +
                  e.data.missing +
                  ' 个组件。建议在有网络时下载剩余资源。'
                : '页面可离线打开。建议在有网络时下载完整的识别和阅读资源。',
        )
      }
      registration.active.postMessage(data, [channel.port2])
    } catch {
      busy(false)
      if (current === ticket.current) text('还未完成离线安装。请联网刷新一次再试。')
    }
  }
  useEffect(() => {
    void send('status')
    if (!import.meta.env.PROD || !('serviceWorker' in navigator)) return
    const controller = new AbortController()
    const { signal } = controller
    void navigator.serviceWorker.ready
      .then((reg) => {
        if (signal.aborted) return
        const check = () => promptUpgrade(!!reg.waiting && !!reg.active)
        function watch() {
          check()
          reg.installing?.addEventListener('statechange', check, { signal })
        }
        watch()
        reg.addEventListener('updatefound', watch, { signal })
      })
      .catch(() => {})
    return () => controller.abort()
  }, [])
  return (
    <section className="sheet stack">
      <h2>离线资源</h2>
      {upgrade && (
        <Banner>
          已有新版。先保存正在做的内容，关闭所有拾问标签页，再重新打开。请勿清除站点数据。
        </Banner>
      )}
      <p>{msg || '检查浏览器缓存…'}</p>
      {!ready && !reading && (
        <button
          className="outline"
          disabled={working || !import.meta.env.PROD}
          onClick={() => send('reading')}
        >
          只准备识字与阅读
        </button>
      )}
      {!ready && (
        <button
          className="outline"
          disabled={working || !import.meta.env.PROD}
          onClick={() => send('offline')}
        >
          <CloudDownload />
          准备离线包
        </button>
      )}
      <small>
        完整离线包包含约 48 MB
        的普通话转写组件和模型。首次打开需要网络。清除站点数据会同时删除本机资料和缓存，离线包不包含你的个人备份。
      </small>
    </section>
  )
}
function Backups() {
  const { lib, save, notice } = useApp()
  const [file, choose] = useState<File>(),
    [pass, password] = useState(''),
    [err, warning] = useState('')
  const [working, busy] = useState(false),
    [archive, review] = useState<Archive>()
  const picker = useRef<HTMLInputElement>(null)
  async function doIt() {
    if (working) return
    busy(true)
    warning('')
    try {
      if (file) review(await unpack(file, pass))
      else {
        download(await pack(lib, pass), '拾问-' + day() + '.shiwen')
        notice('已生成本机加密备份，请保留密码并确认文件下载成功。')
      }
      password('')
    } catch (e) {
      warning(errorText(e))
    } finally {
      busy(false)
    }
  }
  const preview = archive ? mergeArchive(lib, archive) : null
  return (
    <section className="sheet stack">
      <h2>备份与恢复</h2>
      <p>
        包含网页版已保存的材料、附件、录音、位置、答卷、问答、复习计划、课程进度、学习项目和笔记。包含个人书架的文字与批注、网课字幕、学习记录和标为仅本机的内容。学法草稿、练习自述和星图关系只保存在当前浏览器的学习库里，不随账号同步或导出。独立保密夹与笔记分身的授权不包含在备份中。请单独保留网课视频和练习原件，服务口令不会写入。上限
        90 MB。
      </p>
      <small>
        备份文件使用密码加密。密码无法找回，请妥善保管。本功能只支持拾问网页版的 .shiwen 文件。
      </small>
      <div className="row wrap">
        <input
          type="file"
          accept=".shiwen"
          ref={picker}
          hidden
          onChange={(e) => {
            choose(e.target.files?.[0])
            e.target.value = ''
            warning('')
          }}
        />
        <button className="outline" onClick={() => picker.current?.click()}>
          <FileUp />
          {file ? '更换备份' : '选择要恢复的备份'}
        </button>
        {file && (
          <button
            className="link"
            onClick={() => {
              choose(undefined)
              warning('')
            }}
          >
            取消恢复
          </button>
        )}
      </div>
      {file && <p>已选 · {file.name}</p>}
      <Input
        label={file ? '输入备份密码' : '设置备份密码'}
        type="password"
        placeholder="至少 8 位，建议使用独立长密码"
        value={pass}
        set={password}
        max={128}
      />
      <button className="primary" onClick={doIt} disabled={working || pass.length < 8}>
        {working ? <Spinner /> : file ? <FileUp /> : <Download />}
        {file ? '预览恢复内容' : '下载加密备份'}
      </button>
      {err && <Banner tone="bad">{err}</Banner>}
      {preview && archive && (
        <Modal title="核对恢复内容" onClose={() => review(undefined)}>
          <p>
            备份含 {archive.library.entries.length} 条记录和 {archive.blobs.size} 份附件。将新增{' '}
            {preview.added} 条个人资料、
            {preview.next.study.records.length - lib.study.records.length}{' '}
            条课程答题记录。跳过完全相同的记录，另有 {preview.skipped} 条受删除或仅本机设置保护。
            另新增 {preview.next.projects.list.length - lib.projects.list.length} 个项目，
            {preview.next.volumes.list.length - lib.volumes.list.length} 本长文（新导入的书关闭 AI
            和批注导出），{preview.next.films.list.length - lib.films.list.length}{' '}
            段网课记录（不含视频原件），{preview.next.hand.papers.length - lib.hand.papers.length}{' '}
            份公共题库答卷、{preview.next.benches.list.length - lib.benches.list.length}{' '}
            组实验。答卷和实验有差异时另存副本，页边笔记的不同版本可在讲义中切换。短课笔记、同编号项目、短课未交答卷优先使用本机版本，网关回执不从旧备份导入。
          </p>
          <Banner>
            {preview.detached > 0 && (
              <p>
                {preview.detached} 处项目关联与本机原件不一致，恢复时会断开这些关联，保留独立笔记。
              </p>
            )}
            {preview.conflicts}{' '}
            条同编号内容有差异。保留本机版本，同时将恢复副本存入「已存档」，不重复安排提醒。不会按名称覆盖材料。
          </Banner>
          <button
            className="primary"
            onClick={async () => {
              if (
                await save((current) => {
                  if (current.rev !== lib.rev) throw Error('资料刚有变化，请重新预览')
                  return preview.next
                }, preview.uploads)
              ) {
                review(undefined)
                choose(undefined)
                notice('恢复完成，已保留原有资料。')
              }
            }}
          >
            确认合并并保留原件
          </button>
        </Modal>
      )}
    </section>
  )
}
import { ComfortPanel } from './comfort.tsx'

import { MemoryPanel } from './companion-panel.tsx'
export default function Settings() {
  const { lib, save, server, connect, go, notice, id } = useApp()
  const [name, set] = useState(lib.nickname),
    [url, address] = useState(server?.url || 'http://127.0.0.1:8787'),
    [token, secret] = useState('')
  const [error, fail] = useState('')
  function configure() {
    try {
      const value = validateServer({ url, token })
      connect(value)
      secret('')
      fail('')
      notice('已保留在本标签页。首次发送时再连接。')
    } catch (e) {
      fail(errorText(e))
    }
  }
  return (
    <>
      <Title
        title="我的空间"
        subtitle="无需注册就能在本机学习。只有你主动解锁并开启同步，普通学习记录才会自动上传。"
        back={id ? 'item/' + id : 'today'}
      />
      <div className="workgrid settingsgrid">
        <div className="stack">
          <ComfortPanel />
          <MemoryPanel />
          <section className="sheet stack">
            <div className="spread">
              <h2>本机资料</h2>
              <button className="link" onClick={() => go('studio')}>
                共读与接力
              </button>
            </div>
            <button className="soft" onClick={() => go('studio')}>
              <CloudDownload />
              学习账号 · AI 辅导与加密同步
            </button>
            <button className="outline" onClick={() => go('locker')}>
              本机保密夹 · 独立口令
            </button>
            <Trust />
            <div className="row wrap">
              <button className="soft" onClick={() => go('library')}>
                我的资料库
              </button>
              <button className="soft" onClick={() => go('history')}>
                答卷与错题
              </button>
              <button className="soft" onClick={() => go('projects')}>
                学习项目
              </button>
            </div>
            <Input
              label="昵称"
              optional
              max={30}
              placeholder="给自己起个名字"
              value={name}
              set={set}
            />
            <div className="row wrap">
              <button
                className="primary"
                disabled={name.trim() === lib.nickname}
                onClick={async () => {
                  if (await save((d) => ({ ...d, nickname: name.trim() }))) notice('已更新昵称')
                }}
              >
                保存昵称
              </button>
              <button className="outline" onClick={() => go('activity')}>
                <Activity />
                学习足迹
              </button>
              <button className="outline" onClick={() => go('examples')}>
                <BookOpen />
                示例体验
              </button>
            </div>
            <small>
              请在个人设备使用。普通网页记录存于
              IndexedDB，未单独加密。共用浏览器或同一站点的其他脚本可能访问，避免保存敏感材料。
            </small>
          </section>
          <section className="sheet stack">
            <div className="sectionhead">
              <h2>模型服务</h2>
              <span className="pill">{server ? '本页已配置' : '可选 · 当前关闭'}</span>
            </div>
            <p>
              连接自建 DeepSeek 或 Ollama
              网关。可核对问题、原句和你选择提交的那一步。文件、录音、历史对话不会随请求发送。
            </p>
            <ModelLink />
            <Input label="网关地址" value={url} set={address} max={300} />
            <Input
              label="网关口令"
              type="password"
              value={token}
              set={secret}
              placeholder="STUDY_TOKEN"
              max={256}
              help="不填写 DeepSeek API 密钥。口令仅在此标签页内存中，刷新即清除。"
            />
            <Banner tone="warn">
              请仅连接你信任的网关。当前网页来源为 {location.origin}，需要在网关明确允许该来源。
            </Banner>
            {error && <Banner tone="bad">{error}</Banner>}
            <div className="row wrap">
              <button className="primary" disabled={!token} onClick={configure}>
                <Link />
                应用到本页
              </button>
              {server && (
                <button
                  className="outline"
                  onClick={() => {
                    connect(null)
                    secret('')
                    notice('已断开本标签页的模型配置')
                  }}
                >
                  断开
                </button>
              )}
              <a
                className="link"
                href="https://github.com/xkr66607/OneRow-SQL/blob/main/docs/model-service.md"
                target="_blank"
                rel="noreferrer"
              >
                连接教程
              </a>
            </div>
            {id && (
              <button className="soft" onClick={() => go('item/' + id)}>
                回到疑问 <ArrowRight />
              </button>
            )}
          </section>
          <Backups />
        </div>
        <div className="stack">
          <Offline />
          <PhoneImport />
          <section className="sheet stack">
            <h2>关于拾问</h2>
            <small>Web · 1.0.0 Beta 5.1</small>
            <a href="https://github.com/xkr66607/OneRow-SQL" target="_blank" rel="noreferrer">
              源代码与反馈
            </a>
            <a
              href="https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.5.1"
              target="_blank"
              rel="noreferrer"
            >
              下载 Android 版
            </a>
            <a href="./pack/NOTICE.txt" target="_blank" rel="noreferrer">
              字体、模型及开源许可
            </a>
            {import.meta.env.PROD && (
              <a href="./vendor-licenses.txt" target="_blank" rel="noreferrer">
                Web 依赖许可
              </a>
            )}
          </section>
        </div>
      </div>
    </>
  )
}
