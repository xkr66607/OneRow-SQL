import { powerSpans } from './course-powers'

export function CourseLine({ course, value }: { course: string; value: string }) {
  const parts = powerSpans(course, value)
  if (!parts.length) return value
  const content = []
  let from = 0
  for (const { start, end } of parts) {
    content.push(value.slice(from, start))
    // The literal marker travels with the expression when a learner copies it or quotes the source.
    content.push(
      <sup className="sw-power" key={start}>
        <span>^</span>
        {value.slice(start + 1, end)}
      </sup>,
    )
    from = end
  }
  content.push(value.slice(from))
  return <>{content}</>
}
