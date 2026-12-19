import type { Proof } from './evidence.ts'
export function slides(v: Proof) {
  const h = (s: string) =>
    s
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;')
  const para = (s: string) => (s ? '<p>' + h(s) + '</p>' : '')
  const list = (a: string[]) => a.map(para).join('')
  return (
    '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">' +
    '<meta http-equiv="Content-Security-Policy" content="default-src &#39;none&#39;;style-src &#39;unsafe-inline&#39;;base-uri &#39;none&#39;;form-action &#39;none&#39;"><title>' +
    h(v.title) +
    '</title><style>' +
    '*{box-sizing:border-box}body{margin:0;color:#123e31;background:#f8f6ed;font:clamp(18px,2.1vw,36px)/1.65 system-ui;overflow-wrap:anywhere}section{min-height:100vh;display:flex;flex-direction:column;justify-content:center;padding:7vw 9vw;break-after:page;border-top:8px solid #165d4d}section:first-of-type{background:#104d3d;color:white}section:last-of-type{break-after:auto}h1,h2{font-family:serif;line-height:1.3;margin:.5em 0}h1{font-size:2.6em}h2{font-size:1.9em}p{white-space:pre-wrap;margin:.36em 0}small,footer{font-size:.65em}aside{padding-left:1em;border-inline-start:.2em solid #a8b952;font-size:.82em}footer{margin-top:1.3em;border-top:1px solid #97aa9d;padding-top:.6em} @page{size:A4 landscape;margin:14mm}@media print{body{background:white;font-size:16pt}section{min-height:0;padding:4mm}section:first-of-type{color:#123e31;background:white}}' +
    '</style><body><section><small>拾问　/　研究汇报</small><h1>' +
    h(v.title) +
    '</h1>' +
    para(v.author) +
    para(v.audience) +
    list(v.alerts) +
    '</section>' +
    v.sheets
      .map(
        (s) =>
          '<section><small>' +
          s.number +
          ' / ' +
          v.sheets.length +
          '</small><h2>' +
          h(s.title) +
          '</h2>' +
          para(s.text) +
          (s.reason || s.data.length
            ? '<aside>' + para(s.reason) + list(s.data) + '</aside>'
            : '') +
          '<footer>' +
          list(s.refs) +
          list(s.alerts.map((x) => '核对　' + x)) +
          '</footer>' +
          (s.speak ? '<details><summary>讲解提示</summary>' + para(s.speak) + '</details>' : '') +
          '</section>',
      )
      .join('') +
    '<section><h2>引用索引</h2><small>不含原句及原始数据行</small>' +
    list(v.notes) +
    '</section></body></html>'
  )
}
