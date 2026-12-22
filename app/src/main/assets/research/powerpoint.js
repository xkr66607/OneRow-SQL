// Runs in a dedicated same-origin Worker on the web and a network-disabled WebView on Android.
// Input is a projection of the already approved paper. No identifiers, draft history, source
// documents, arbitrary markup, URLs, images or links are accepted as presentation objects.
;(function () {
  'use strict'
  const native = typeof window !== 'undefined'
  const maxBytes = 6 * 1024 * 1024
  const maxPages = 120
  const fontFace = 'Microsoft YaHei'
  const units = 11.62 * 72
  const ink = '123F34'
  const sage = 'C8F594'
  const page = 'FAF9F2'

  function clean(value) {
    if (typeof value !== 'string') throw Error('invalid')
    return value.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]/g, ' ')
      .replace(/\r\n?/g, '\n').replace(/\t/g, '    ')
  }

  // Limit line lengths before asking Office to lay out the native text box. The conservative
  // fallback also works on older Android WebViews without a worker-side Canvas implementation.
  function lines(value, size) {
    const result = []
    const limit = units / size
    let line = '', width = 0
    for (const glyph of clean(value)) {
      const advances = /[a-z0-9]/.test(glyph) ? 0.69 : /^[ '\-.,:;!iIl|]$/.test(glyph) ? 0.43 : 1.08
      if (glyph === '\n' || width + advances > limit) {
        result.push(line)
        line = ''
        width = 0
        if (glyph === '\n') continue
      }
      line += glyph
      width += advances
    }
    result.push(line)
    return result
  }

  async function generate(paper) {
    if (JSON.stringify(paper).length > 96000 || !paper.parts.length || paper.parts.length > 36)
      throw Error('limit')
    const pres = new PptxGenJS()
    pres.layout = 'LAYOUT_WIDE'
    pres.author = clean(paper.author)
    pres.title = clean(paper.title)
    pres.company = ''
    pres.subject = clean(paper.audience)
    const pages = []

    function section(label, title, body, speech, sources, cover) {
      let headSize = cover ? 38 : 30
      while (headSize > 19 && lines(title, headSize).length > 3) headSize -= 2
      const heading = lines(title, headSize)
      if (heading.length > 7) throw Error('breaks')
      const top = 0.99 + heading.length * headSize * 1.42 / 72 + 0.31
      const size = cover ? 18 : label === '引用索引' ? 17 : 21
      const count = Math.floor((6.7 - top) * 72 / (size * 1.42))
      if (count < 2) throw Error('breaks')
      const all = body.flatMap((x) => lines(x, size))
      const total = Math.max(1, Math.ceil(all.length / count))
      if (pages.length + total > maxPages) throw Error('limit')
      const note = [speech, ...sources].filter(Boolean).map(clean).join('\n\n')
      for (let part = 0; part < total; part++) {
        pages.push({
          cover, heading, headSize, top, size, note,
          rows: all.slice(part * count, part * count + count),
          label: total > 1 ? label + '   ·   ' + (part + 1) + ' / ' + total : label,
        })
      }
    }

    const references = paper.citations.map(clean)
    section('研究汇报', paper.title,
      [paper.author, paper.audience, ...paper.notes].filter(Boolean), '', [], true)
    for (const part of paper.parts) {
      const refs = references.filter(s => part.references.some(n => s.startsWith('[' + n + ']')))
      section('第 ' + part.number + ' 段', part.title, part.lines, part.speech, refs, false)
    }
    if (references.length) section('引用索引', '资料与位置', references, '', [], false)

    pages.forEach((p, i) => {
      const slide = pres.addSlide()
      slide.background = { color: p.cover ? ink : page }
      function write(text, y, h, size, color, name, bold = false) {
        if (!text) return
        slide.addText(text, {
          x: 0.82, y, w: 11.7, h, margin: 0, fontSize: size, fontFace, lang: 'zh-CN', bold,
          color, wrap: false, valign: 'top', paraSpaceAfter: 0, paraSpaceBefore: 0,
          objectName: name, lineSpacing: size * 1.38,
        })
      }
      write(p.label, 0.37, 0.37, 14, p.cover ? sage : '326852', '章节', true)
      write(p.heading.join('\n'), 0.93, p.top - 1.13, p.headSize, p.cover ? 'FFFFFF' : ink, '标题', true)
      write(p.rows.join('\n'), p.top, 6.84 - p.top, p.size, p.cover ? 'E9F3DC' : '253D37', '正文')
      write((i + 1) + ' / ' + pages.length, 6.98, 0.34, 11, p.cover ? sage : '486C60', '页码')
      if (p.note) slide.addNotes(p.note)
    })
    const data = await pres.write({ outputType: native ? 'base64' : 'arraybuffer', compression: true })
    if (native ? data.length > maxBytes * 4 / 3 : data.byteLength > maxBytes) throw Error('limit')
    return data
  }

  async function receive(e) {
    const port = native ? e.ports[0] : self
    // The ZIP scheduler probes window.postMessage with a portless event on startup.
    // Consume the listener only when the Android message port has actually arrived.
    if (!port) return
    self.removeEventListener('message', receive)
    try {
      if (!native) {
        const url = new URL(e.data.vendor)
        if (url.origin !== self.location.origin || !url.pathname.includes('/pptx.vendor'))
          throw Error('asset')
        importScripts(url.href)
      }
      const data = await generate(native ? JSON.parse(e.data) : e.data.paper)
      if (native) {
        for (let i = 0; i < data.length; i += 32768) port.postMessage(data.slice(i, i + 32768))
        port.postMessage('done')
      } else port.postMessage(data, [data])
    } catch (e) {
      port.postMessage(e.message === 'limit' ? 'limit' : e.message === 'breaks' ? 'breaks' : 'error')
    }
  }
  self.addEventListener('message', receive)
})()
