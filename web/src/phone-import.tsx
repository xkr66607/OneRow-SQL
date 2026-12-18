import { useRef, useState } from 'react'
import { Smartphone } from 'lucide-react'
import { readAndroid, previewPhone, importPhone, type AndroidRecords } from './phone.ts'
import { Banner, Modal, errorText, useApp } from './ui.tsx'
import { stamp } from './model.ts'

export function PhoneImport() {
  const { lib, save, notice, library } = useApp()
  const [data, view] = useState<AndroidRecords>(),
    [error, warn] = useState(''),
    [working, busy] = useState(false)
  const [picked, choose] = useState<string[]>([]),
    [plans, schedule] = useState(false)
  const picker = useRef<HTMLInputElement>(null)
  const rows = data ? previewPhone(lib, data.entries) : []
  const selected = rows.filter(
    (r) => r.state !== 'duplicate' && r.state !== 'blocked' && picked.includes(r.entry.id),
  )
  const available = rows.filter((r) => r.state !== 'duplicate' && r.state !== 'blocked')
  const clashes = selected.filter((r) => r.state === 'conflict').length
  async function open(file: File) {
    busy(true)
    warn('')
    try {
      const records = await readAndroid(file)
      if (!records.entries.length) throw Error('没有可导入的记录。仅接收可用、非保密的个人文字。')
      choose([])
      schedule(false)
      view(records)
    } catch (e) {
      warn(errorText(e))
    } finally {
      busy(false)
    }
  }
  async function apply() {
    if (!selected.length || working) return
    busy(true)
    try {
      const ok = await save((current) => {
        if (current.rev !== lib.rev) throw Error('资料已变化，请重新核对导入预览。')
        return importPhone(
          current,
          selected.map((r) => r.entry),
          plans,
        )
      })
      if (ok) {
        const archived = selected.filter((r) => r.state === 'conflict' || r.entry.archived).length
        view(undefined)
        library()
        notice(
          '已带入 ' +
            selected.length +
            ' 条安卓文字' +
            (archived ? '，其中 ' + archived + ' 条在「已存档」' : '') +
            '。默认仅限本机。',
        )
      }
    } finally {
      busy(false)
    }
  }
  return (
    <section className="sheet stack">
      <h2>从安卓接着学</h2>
      <p>在拾问安卓端打开「我的 → 隐私与导出」，将导出的 JSON 传到自己的电脑，选择要带入的文字。</p>
      <small>
        文件是明文。只在个人设备导入。不会上传，不含原图、PDF 或录音。手机和网页以后各自保存。
      </small>
      <input
        type="file"
        ref={picker}
        aria-label="选择安卓记录"
        hidden
        accept=".json,application/json"
        onChange={(t) => {
          const file = t.target.files?.[0]
          t.target.value = ''
          if (file) void open(file)
        }}
      />
      <button className="outline" disabled={working} onClick={() => picker.current?.click()}>
        <Smartphone />
        {working ? '正在处理…' : '选择安卓文字记录'}
      </button>
      {error && <Banner tone="bad">{error}</Banner>}
      {data && (
        <Modal
          title="选择要带到网页的疑问"
          onClose={() => {
            if (!working) view(undefined)
          }}
          wide
        >
          <p>
            可选 {available.length} 条，已导入 {rows.length - available.length} 条。
            {data.skipped ? '另有 ' + data.skipped + ' 条受限或格式不兼容，已忽略。' : ''}
          </p>
          <small>
            原文和笔记可以继续使用。原作答与修订仅供回看，不计入新的学习足迹。默认禁止发给
            AI，可在每条疑问的「管理」里改动。
          </small>
          {available.length > 0 && (
            <button
              className="link"
              disabled={working}
              onClick={() =>
                choose(selected.length === available.length ? [] : available.map((r) => r.entry.id))
              }
            >
              {selected.length === available.length ? '清空选择' : '选择全部可导入记录'}
            </button>
          )}
          <div className="quotes">
            {rows.map(({ entry: e, state }) => (
              <label className="quote" key={e.id}>
                <input
                  type="checkbox"
                  aria-label={e.prompt}
                  disabled={working || state === 'duplicate' || state === 'blocked'}
                  checked={state !== 'duplicate' && state !== 'blocked' && picked.includes(e.id)}
                  onChange={(t) =>
                    choose(t.target.checked ? [...picked, e.id] : picked.filter((k) => k !== e.id))
                  }
                />
                <div>
                  <strong>{e.prompt}</strong>
                  <br />
                  <small>
                    {e.course} · {stamp(e.updated)} ·{' '}
                    {state === 'blocked'
                      ? '本机已删除，跳过旧副本'
                      : state === 'duplicate'
                        ? '已导入，跳过'
                        : state === 'conflict'
                          ? '另一版本，单独存档'
                          : e.archived
                            ? '仅存档'
                            : '新增'}
                  </small>
                </div>
              </label>
            ))}
          </div>
          {clashes > 0 && (
            <Banner tone="warn">
              {clashes} 条在网页已有另一版本，将作为副本放进「已存档」。原有资料和计划保持不变。
            </Banner>
          )}
          {selected.some(
            ({ entry: e, state }) => state === 'new' && (e.due.manual || e.due.star),
          ) && (
            <label className="check">
              <input
                type="checkbox"
                disabled={working}
                checked={plans}
                onChange={(ev) => schedule(ev.target.checked)}
              />
              带入新记录的手动复习和收藏日期
            </label>
          )}
          <div className="row wrap">
            <button className="primary" disabled={!selected.length || working} onClick={apply}>
              确认导入 {selected.length} 条
            </button>
            <button className="outline" disabled={working} onClick={() => view(undefined)}>
              取消
            </button>
          </div>
        </Modal>
      )}
    </section>
  )
}
