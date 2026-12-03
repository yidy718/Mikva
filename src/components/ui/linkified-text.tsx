import { Fragment } from 'react'

const URL_RE = /(https?:\/\/[^\s<>"')]+)/g

/** Plain text with its http(s) links made clickable (no HTML from the text is ever rendered). */
export function LinkifiedText({ text, className }: { text: string; className?: string }) {
  const parts = text.split(URL_RE)
  return (
    <span dir="auto" className={className}>
      {parts.map((p, i) => i % 2 === 1
        ? <a key={i} href={p} target="_blank" rel="noopener noreferrer nofollow" className="text-primary underline break-all">{p.replace(/^https?:\/\/(www\.)?/, '').replace(/\/$/, '')}</a>
        : <Fragment key={i}>{p}</Fragment>)}
    </span>
  )
}
