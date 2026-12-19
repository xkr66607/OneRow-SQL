// Classical worker so the upstream UMD module runs outside the React UI.
// No service URL, page content or file path is accepted from the caller.
importScripts('./vosk.js')
let model,
  recognizer,
  finishing = false,
  active = false
function done() {
  try {
    recognizer?.remove()
    model?.terminate()
  } catch {}
  self.close()
}
self.onmessage = async ({ data }) => {
  try {
    if (data.type === 'init' && !active) {
      active = true
      model = await self.Vosk.createModel(
        new URL('./zh-0.22-3af8b0e7e0.bin', self.location.href).href,
        -1,
      )
      recognizer = new model.KaldiRecognizer(16000)
      recognizer.on('error', () => self.postMessage({ type: 'error' }))
      recognizer.setWords(true)
      recognizer.on('result', (event) => {
        self.postMessage({
          type: 'words',
          words: event.result?.result ?? [],
          text: event.result?.text ?? '',
        })
        if (finishing) {
          self.postMessage({ type: 'end' })
          done()
        } else self.postMessage({ type: 'ready' })
      })
      recognizer.on('partialresult', () => self.postMessage({ type: 'ready' }))
      self.postMessage({ type: 'ready' })
    } else if (
      data.type === 'audio' &&
      data.samples instanceof Float32Array &&
      data.samples.length <= 64000 &&
      !finishing
    ) {
      recognizer.acceptWaveformFloat(data.samples, 16000)
    } else if (data.type === 'flush') {
      finishing = true
      recognizer.retrieveFinalResult()
    } else if (data.type === 'stop') done()
  } catch {
    self.postMessage({ type: 'error' })
    done()
  }
}
