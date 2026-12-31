import { BasePage } from '@zeppos/zml/base-page'
import { connectStatus } from '@zos/ble'
import { getDeviceInfo } from '@zos/device'
import {
  pauseDropWristScreenOff,
  pausePalmScreenOff,
  resetDropWristScreenOff,
  resetPageBrightTime,
  resetPalmScreenOff,
  setPageBrightTime,
} from '@zos/display'
import { Battery } from '@zos/sensor'
import { align, createWidget, prop, widget } from '@zos/ui'
import { Counter } from '../shared/counter'

const MAX_BRIGHT_MS = 2147483000
// Im lặng quá mức này thì chào lại để nối lại đường truyền.
const QUIET_MS = 6000
// Báo mỗi đợt im lặng trong vài xác nhận liền nhau, phòng khi xác nhận đầu bị mất.
const REPORT_TIMES = 3

Page(
  BasePage({
    onInit() {
      this.counter = new Counter()
      this.boot = Math.random().toString(36).slice(2, 10)
      this.battery = new Battery()
      this.lastMessageAt = 0
      this.lastHelloAt = 0
      this.quiet = { checks: 0, down: 0, failed: 0 }
      this.report = ''
      this.reportLeft = 0
      this.status = 'Đang nối điện thoại...'
      // Màn hình tắt khoảng 10 giây thì hệ thống thoát mini app, nên giữ sáng suốt lượt đo.
      setPageBrightTime({ brightTime: MAX_BRIGHT_MS })
      pauseDropWristScreenOff({ duration: 0 })
      pausePalmScreenOff({ duration: 0 })
    },

    build() {
      const { width, height } = getDeviceInfo()
      const row = (y, h, size, color) =>
        createWidget(widget.TEXT, {
          x: Math.round(width * 0.1),
          y: Math.round(height * y),
          w: Math.round(width * 0.8),
          h: Math.round(height * h),
          text_size: Math.round(width * size),
          color,
          align_h: align.CENTER_H,
          align_v: align.CENTER_V,
          text: '',
        })
      this.seqText = row(0.2, 0.26, 0.2, 0xffffff)
      this.countText = row(0.48, 0.12, 0.07, 0x7fd18b)
      this.statusText = row(0.62, 0.1, 0.055, 0xb0b0b0)
      this.render()
      this.hello()
      this.timer = setInterval(() => this.checkLink(), 1000)
    },

    checkLink() {
      const now = Date.now()
      if (now - this.lastMessageAt >= QUIET_MS) {
        this.quiet.checks++
        if (!connectStatus()) this.quiet.down++
      }
      if (now - this.lastMessageAt < QUIET_MS || now - this.lastHelloAt < QUIET_MS) return
      this.status = 'Mất tín hiệu, đang nối lại'
      this.render()
      this.hello()
    },

    hello() {
      this.lastHelloAt = Date.now()
      this.tell({ method: 'hello', params: { boot: this.boot } })
    },

    tell(msg) {
      this.call(msg).catch((error) => {
        this.quiet.failed++
        this.error(`${msg.method} failed`, error)
      })
    },

    // Trong lúc im lặng, Bluetooth có thật sự ngắt không? Kèm vào xác nhận để điện thoại ghi log.
    endQuiet(now) {
      const { checks, down, failed } = this.quiet
      if (checks || failed) {
        this.report = `silent-${now - this.lastMessageAt}.checks-${checks}.down-${down}.failed-${failed}`
        this.reportLeft = REPORT_TIMES
      }
      this.quiet = { checks: 0, down: 0, failed: 0 }
    },

    onCall(msg) {
      const now = Date.now()
      if (this.lastMessageAt) this.endQuiet(now)
      this.lastMessageAt = now
      if (msg.method === 'pkt') {
        if (!this.counter.receive(msg.params)) return
        const { run, seq, rx } = this.counter
        const battery = this.battery.getCurrent()
        const diag = this.reportLeft > 0 ? this.report : undefined
        if (this.reportLeft > 0) this.reportLeft--
        this.tell({ method: 'ack', params: { run, seq, rx, boot: this.boot, battery, diag } })
        this.status = `Pin ${battery}%`
      } else if (msg.method === 'link') {
        this.status = msg.params.ok ? 'Đã nối, chờ gói' : `Lỗi: ${msg.params.error}`
        // Giữ Side Service hoạt động khi chưa có gói nào để xác nhận.
        this.tell({ method: 'alive' })
      }
      this.render()
    },

    render() {
      if (!this.seqText) return
      const { seq, total, rx, missed } = this.counter
      this.seqText.setProperty(prop.TEXT, String(seq))
      this.countText.setProperty(prop.TEXT, total ? `nhận ${rx}  mất ${missed}` : '')
      this.statusText.setProperty(prop.TEXT, this.status)
    },

    onDestroy() {
      clearInterval(this.timer)
      resetPageBrightTime()
      resetDropWristScreenOff()
      resetPalmScreenOff()
    },
  }),
)
