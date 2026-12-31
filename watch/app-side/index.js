import { BaseSideService } from '@zeppos/zml/base-side'
import { Relay } from '../shared/relay'

// Giữ một mã cho mỗi lần cài, để điện thoại chỉ đưa dữ liệu cho đúng Side Service này.
function pairKey() {
  const storage = settings.settingsStorage
  let key = storage.getItem('pair_key')
  if (!key) {
    key = ''
    while (key.length < 32) key += Math.random().toString(36).slice(2)
    key = key.slice(0, 32)
    storage.setItem('pair_key', key)
  }
  return key
}

AppSideService(
  BaseSideService({
    onInit() {
      this.relay = new Relay({
        fetch: (request) => fetch(request),
        send: (msg) => this.call(msg),
        log: (text) => this.log(text),
        key: pairKey(),
      })
    },
    onCall(msg) {
      this.relay.onWatchMessage(msg)
    },
    onDestroy() {
      this.relay.stop()
    },
  }),
)
