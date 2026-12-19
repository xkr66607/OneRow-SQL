import { useState } from 'react'
import { ShieldCheck, ChevronRight } from 'lucide-react'
import { useApp, Modal } from './ui.tsx'
import { stamp } from './model.ts'
import { modes } from './service.ts'

const status = {
  started: '已确认 · 是否送达未知',
  ok: '已收到网关回复',
  lost: '请求未完成 · 送达未知',
  cancelled: '本机已停止 · 可能已送达',
}
export function Trust() {
  const { lib, server, go, save } = useApp()
  const [open, show] = useState(false)
  const only = lib.entries.filter((e) => e.local)
  return (
    <>
      <button className="queueitem sheet trust-open" onClick={() => show(true)}>
        <ShieldCheck />
        <span>
          <b>我的资料去了哪里？</b>
          <small>
            {lib.entries.length} 条资料 · {only.length} 条仅本机 · {lib.receipts.length} 次发送确认
          </small>
        </span>
        <ChevronRight />
      </button>
      {open && (
        <Modal title="我的资料去了哪里？" onClose={() => show(false)} wide>
          <h3>留在这个浏览器</h3>
          <p>
            笔记、练习、错题、选区和录音保存在当前网站的浏览器存储，未单独加密。浏览器清理可能导致丢失。图片文字识别与内置短课匹配在本机完成，无须把内容发给服务商。
          </p>
          <small>
            网站和离线资源加载会正常联网。首次加载成功后，已缓存的短课可以断网使用。打开站外来源会访问相应网站。
          </small>
          <h3>什么时候会外发</h3>
          <p>
            问 AI 时，经你逐次确认，只向网关发送问题、模式和选定的 1 至 4
            句。选「看我的思路」会额外提交你确认的尝试。网关可能转给模型服务商，停止请求无法撤回对方已取得的内容。不会把照片、音频、笔记库或全部答卷附加给模型。
          </p>
          <p>
            当前网关　{server?.url || '未连接'}
            。可在资料详情的管理菜单中设为仅本机，阻止后续模型发送。
          </p>
          <details>
            <summary>删除、备份与边界</summary>
            <p>
              保留加密备份、截图或导出文件的人仍有副本。本机记住已删编号，在恢复旧备份时跳过该记录。清空浏览器或换设备后可能没有这份记录。备份包含仅本机内容，服务口令与本页的网关回执不随备份导出。
            </p>
            <p>
              {lib.blocked.length} 条个人资料、{lib.study.removed.length}{' '}
              份答卷有本地删除标记。课程退出只暂停提醒。发送确认与学习记录分开，删除单条资料会一并清除关联确认。
            </p>
          </details>
          <h3>本机发送记录 · 最近 200 次</h3>
          <small>
            从 Beta 3
            开始保存。只留网关地址、时间、请求方式、原句编号与结果，不留口令和内容。网关实际留存期限请向运营方确认。
          </small>
          {!lib.receipts.length && <p>本机暂无记录。</p>}
          <div className="trail">
            {lib.receipts.map((r) => {
              const e = lib.entries.find((x) => x.id === r.entry)
              return (
                <button
                  key={r.id}
                  className="queueitem"
                  disabled={!e}
                  onClick={() => go('item/' + r.entry)}
                >
                  <span>
                    <b>{status[r.state]}</b>
                    <small>
                      {stamp(r.at)} · {r.dest}
                    </small>
                    <small>
                      {modes[r.mode]} · 第 {r.version} 版 · {r.refs.join('、')}
                      {e?.version !== r.version ? ' · 历史版本' : ''}
                    </small>
                  </span>
                  <ChevronRight />
                </button>
              )
            })}
          </div>
          {only.length > 0 && (
            <button className="outline" onClick={() => go('library')}>
              管理我的资料
            </button>
          )}
          {lib.receipts.length > 0 && (
            <button
              className="textbutton"
              onClick={async () => {
                if (window.confirm('清除本机发送记录？资料和模型答复继续保留。'))
                  await save((d) => ({ ...d, receipts: [] }))
              }}
            >
              清除本机发送记录
            </button>
          )}
        </Modal>
      )}
    </>
  )
}
