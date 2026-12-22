import type { Preview } from './trail.ts'
import { dueMs, type Todo } from './term.ts'

// Revisions contain the previous value. A room or assignee change alone keeps the lesson.
export function lessonVersion(t: Todo) {
  let later: Pick<Todo, 'title' | 'date' | 'time'> = t
  for (const before of t.history) {
    if (before.title !== later.title || before.date !== later.date || before.time !== later.time)
      return before.at
    later = before
  }
  return 0
}
export function lessonState(t: Todo, previews: Preview[], at = Date.now()) {
  const version = lessonVersion(t)
  const earlier = previews.filter((x) => x.id === t.id).sort((a, b) => b.updated - a.updated)
  const current = earlier.filter(
    (x) => x.day === t.date && x.title === t.title && x.updated >= version,
  )
  const active = !t.closed && !t.done && dueMs(t) > at
  const latest = current[0]
  const changed = !latest && !!earlier.length
  const status = !active
    ? '只看预习记录'
    : changed
      ? '调课后重选章节'
      : latest?.score === '跳过'
        ? '已跳过预习'
        : latest?.score
          ? '查看课前自测'
          : latest
            ? '继续五分钟预习'
            : '五分钟预习'
  return { version, earlier, current, active, changed, latest, status }
}
export function upcomingLessons(tasks: Todo[], at = Date.now()) {
  return tasks
    .filter((t) => !t.closed && !t.done && dueMs(t) > at)
    .sort((a, b) => Number(b.kind === '上课') - Number(a.kind === '上课') || dueMs(a) - dueMs(b))
}
