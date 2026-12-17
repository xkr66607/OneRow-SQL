import { createGateway } from './app.mjs'
import { provider } from './providers.mjs'

const port = Number(process.env.PORT || 8787)
if (!Number.isSafeInteger(port) || port < 1024 || port > 65535) throw Error('Invalid PORT')
const server = createGateway({ token: process.env.STUDY_TOKEN, ask: provider(), webOrigin: process.env.STUDY_WEB_ORIGIN })
server.listen(port, '127.0.0.1', () =>
  console.info(
    '拾问服务已监听 http://127.0.0.1:' + port + ' · ' + (process.env.STUDY_PROVIDER || 'ollama'),
  ),
)
for (const name of ['SIGINT', 'SIGTERM'])
  process.once(name, () => {
    server.close()
    server.closeIdleConnections()
  })
