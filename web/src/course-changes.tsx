import { useMemo, useState } from 'react'
import { useWorkbook } from './workbook-ui.tsx'
import type { Syllabus } from './syllabus-types.ts'
import { changes, correct } from './course-updates.ts'

export function Changes({ course: c }: { course: Syllabus }) {
  const { w, write, go, notice } = useWorkbook()
  const [limit, more] = useState(5)
  const list = useMemo(() => changes(c, w), [c, w])
  if (!list.length) return null
  const n = list.filter((r) => r.restore).length
  return (
    <details className="sw-pad sw-updates">
      <summary>
        新版与你有关的变化 · {list.length} 处{n > 0 ? '，可恢复 ' + n + ' 题' : ''}
      </summary>
      <p>
        对照本机旧版答卷和打开过的段落。核对依据为「{c.title}」{c.version}{' '}
        自编讲义，原答和自评都保留。
      </p>
      {list
        .slice(0, limit)
        .map(({ lesson, heading, sheet, answer, reason, before, after, from, restore }, i) => (
          <section className="sw-task" key={sheet ? sheet.id + '-' + answer!.key : 'text-' + i}>
            <small>
              第 {lesson} 节 · {from} → {c.version}
            </small>
            <h3>{heading}</h3>
            {answer && <p>我的原答　{answer.chosen}</p>}
            <div className="sw-mine">
              <small>当时看到的内容</small>
              <p>{before}</p>
            </div>
            <div className="sw-exposition">
              <small>本版依据</small>
              <p>{after}</p>
            </div>
            <p>{reason}</p>
            {sheet && answer && (
              <div className="sw-actions">
                {(restore || answer.correction) && (
                  <button
                    className={restore ? 'primary' : 'outline'}
                    onClick={async () => {
                      const undo = !!answer.correction
                      if (await write((b) => correct(b, c, sheet, answer, undo)))
                        notice(undo ? '已恢复旧版判定。' : '已恢复计分。原有提示记录与自评不变。')
                    }}
                  >
                    {restore ? '确认恢复计分' : '撤销这次更正'}
                  </button>
                )}
                <button className="link" onClick={() => go('marked/' + sheet.id)}>
                  查原答卷
                </button>
              </div>
            )}
          </section>
        ))}
      {list.length > limit && (
        <button className="link" onClick={() => more(limit + 10)}>
          继续核对
        </button>
      )}
    </details>
  )
}
