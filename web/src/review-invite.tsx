import { useState } from 'react'
import { discussionOffer, type Offer } from './discussion.ts'
import type { Idea } from './dossier.ts'
import { topics } from './idea.ts'
import type { PageData } from './manuscript-sources.tsx'
import { discussionAccess, discuss } from './studio.tsx'
import { useApp, Modal, Banner, errorText } from './ui.tsx'

export function InviteReview({
  page,
  number,
  ready,
}: {
  page: PageData
  number: number
  ready: boolean
}) {
  const { lib } = useApp()
  const { p, d } = page
  const part = d.draft.paragraphs[number - 1]
  const edition = d.versions.length
  if (!edition) return null
  const offer = discussionOffer(lib, {
    project: p.id,
    para: part.id,
    edition,
    at: d.versions[edition - 1].at,
  })
  return (
    <SendReview
      offer={offer}
      ready={ready}
      label={'邀请评议第 ' + number + ' 段'}
      caption={'第 ' + edition + ' 版 · 第 ' + number + ' 段'}
      issue={'此段与第 ' + edition + ' 版不同，请先在版本页保存。'}
    />
  )
}

export function InviteIdea({ page, idea, ready }: { page: PageData; idea: Idea; ready: boolean }) {
  const { lib } = useApp()
  const { d, p } = page
  const [show, open] = useState(false)
  const [mask, pick] = useState(0)
  const index = d.ideas.findLastIndex((x) => x.origin === idea.origin)
  if (idea.status !== '选为课题' || d.ideas[index]?.id !== idea.id) return null
  const offer = mask
    ? discussionOffer(lib, {
        project: p.id,
        para: idea.id,
        edition: index + 1,
        at: idea.at,
        ideaFields: mask,
      })
    : undefined
  return (
    <>
      <button
        className="outline"
        onClick={() => {
          open(!show)
          pick(0)
        }}
      >
        {show ? '收起分享选项' : '请小组评议这个课题'}
      </button>
      {show && (
        <div className="ms-idea-capture">
          <small>
            只允许评议，作者、原件、录音和其他判断不会附带。更新这次判断后，会尝试关闭旧评议。
          </small>
          {topics.map(({ bit, label }) => (
            <label key={bit} className="toggle">
              <input
                type="checkbox"
                checked={!!(mask & bit)}
                onChange={(e) => pick(e.target.checked ? mask | bit : mask & ~bit)}
              />
              分享{label}
            </label>
          ))}
          {mask ? (
            <SendReview
              key={mask}
              offer={offer}
              ready={ready}
              label="预览选中内容"
              caption="小组课题 · 仅所选字段"
              issue="这次判断或关联依据需要重新核对。"
            />
          ) : (
            <small>请选择愿意发给小组的内容。</small>
          )}
        </div>
      )}
    </>
  )
}

function SendReview({
  offer,
  ready,
  label,
  caption,
  issue,
}: {
  offer?: Offer
  ready: boolean
  label: string
  caption: string
  issue: string
}) {
  const { go } = useApp()
  const [id, choose] = useState('')
  const [approved, agree] = useState('')
  const [busy, wait] = useState(false)
  const [error, warn] = useState('')
  const access = discussionAccess()
  const current = offer ? JSON.stringify(offer) : ''
  const allow = !!current && current === approved
  async function publish() {
    if (!offer || !allow || busy || !ready || !id) return
    wait(true)
    warn('')
    try {
      const room = await discuss(offer, id)
      choose('')
      go('room/' + room)
    } catch (e) {
      warn(errorText(e))
    } finally {
      wait(false)
    }
  }
  return (
    <>
      <button
        className="link"
        disabled={!ready || !offer}
        onClick={() => {
          choose(crypto.randomUUID())
          agree('')
          warn('')
        }}
      >
        {label}
      </button>
      {ready && !offer && <small>{issue}</small>}
      {id && (
        <Modal
          title="单段评议"
          onClose={() => {
            if (!busy) choose('')
          }}
        >
          {offer && ready ? (
            <>
              <small>{caption} · 以下为发送的全部正文，换行已合并</small>
              <blockquote className="studio-quote">{offer.body}</blockquote>
              <p>
                此服务会保存这段文字一天。其他段落、标题、讲稿、原件、题录和实验明细不会随附。批准后同学仅能阅读或批注这一段。
              </p>
              <small>
                本机保留编号，引用失效时会尝试关闭评议。离线或换账号后，服务收到撤回前仍可访问。请在此设备用原账号联网回共读室复核，另存副本无法收回。
              </small>
              {access === 'ready' ? (
                <>
                  <label className="toggle">
                    <input
                      type="checkbox"
                      disabled={busy}
                      checked={allow}
                      onChange={(e) => agree(e.target.checked ? current : '')}
                    />
                    我有权发布本段，已删除敏感内容，同意失效后关闭评议
                  </label>
                  <button className="primary" disabled={!allow || busy} onClick={publish}>
                    只发布这一段
                  </button>
                </>
              ) : access === 'login' ? (
                <button className="outline" onClick={() => go('studio')}>
                  登录共读后返回选段
                </button>
              ) : (
                <Banner tone="warn">当前服务不支持单段评议，请升级后重新登录。</Banner>
              )}
            </>
          ) : (
            <Banner tone="warn">本段或权限已改变，不能继续发布。</Banner>
          )}
          {error && <Banner tone="bad">{error}</Banner>}
        </Modal>
      )}
    </>
  )
}
