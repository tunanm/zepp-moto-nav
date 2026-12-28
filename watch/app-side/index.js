import { BaseSideService } from '@zeppos/zml/base-side'
import { Relay } from '../shared/relay'

AppSideService(
  BaseSideService({
    onInit() {
      this.relay = new Relay({
        fetch: (request) => fetch(request),
        send: (msg) => this.call(msg),
        log: (text) => this.log(text),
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
