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
import { Battery, Vibrator, VIBRATOR_SCENE_DURATION } from '@zos/sensor'
import { align, createWidget, prop, text_style, widget } from '@zos/ui'
import { Counter } from '../shared/counter'
import { Tracker } from '../shared/tracker'

const MAX_BRIGHT_MS = 2147483000
// Im lặng quá mức này thì chào lại để nối lại đường truyền.
const QUIET_MS = 6000
// Báo mỗi đợt im lặng trong vài xác nhận liền nhau, phòng khi xác nhận đầu bị mất.
const REPORT_TIMES = 3
const TICK_MS = 250
const ARROW = 160

const WHITE = 0xffffff
const GRAY = 0xb0b0b0
const GREEN = 0x7fd18b
const RED = 0xff5a4f

const NAV_STATUS = { wait: 'Đang tìm đường...', re: 'Đang tính lại đường', end: 'Đã đến nơi' }

const TURN_NAMES = {
  s: 'đi thẳng',
  l: 'rẽ trái',
  r: 'rẽ phải',
  sl: 'chếch trái',
  sr: 'chếch phải',
  hl: 'ngoặt trái',
  hr: 'ngoặt phải',
  ul: 'quay đầu',
  ur: 'quay đầu',
  kl: 'giữ trái',
  kr: 'giữ phải',
  o: 'vòng xuyến',
  ol: 'vòng xuyến, trái',
  or: 'vòng xuyến, phải',
  os: 'vòng xuyến, thẳng',
  ou: 'vòng xuyến, quay đầu',
  d: 'đến nơi',
  f: 'lên phà',
}

Page(
  BasePage({
    onInit() {
      this.counter = new Counter()
      this.tracker = new Tracker()
      this.navigating = false
      this.boot = Math.random().toString(36).slice(2, 10)
      this.battery = new Battery()
      this.vibrator = new Vibrator()
      this.lastMessageAt = 0
      this.lastHelloAt = 0
      this.lastCheckAt = 0
      this.quiet = { checks: 0, down: 0, failed: 0 }
      this.report = ''
      this.reportLeft = 0
      this.status = 'Đang nối điện thoại...'
      this.drawn = {}
      // Màn hình tắt khoảng 10 giây thì hệ thống thoát mini app, nên giữ sáng suốt chuyến đi.
      setPageBrightTime({ brightTime: MAX_BRIGHT_MS })
      pauseDropWristScreenOff({ duration: 0 })
      pausePalmScreenOff({ duration: 0 })
    },

    build() {
      const { width, height } = getDeviceInfo()
      const text = (y, h, size, color) =>
        createWidget(widget.TEXT, {
          x: Math.round(width * 0.1),
          y: Math.round(height * y),
          w: Math.round(width * 0.8),
          h: Math.round(height * h),
          text_size: Math.round(width * size),
          color,
          align_h: align.CENTER_H,
          align_v: align.CENTER_V,
          text_style: text_style.ELLIPSIS,
          text: '',
        })
      this.widgets = {
        arrow: createWidget(widget.IMG, {
          x: Math.round((width - ARROW) / 2),
          y: Math.round(height * 0.11),
          src: 'turn-none.png',
        }),
        big: text(0.45, 0.18, 0.16, WHITE),
        road: text(0.63, 0.1, 0.065, WHITE),
        next: text(0.73, 0.08, 0.052, GRAY),
        status: text(0.8, 0.07, 0.05, GRAY),
        // Điều khoản của Google yêu cầu ghi nguồn cạnh dữ liệu dẫn đường.
        source: text(0.87, 0.06, 0.035, GRAY),
      }
      this.render()
      this.hello()
      this.timer = setInterval(() => this.onTick(), TICK_MS)
    },

    onTick() {
      const now = Date.now()
      if (this.navigating) {
        this.buzz(this.tracker.tick(now))
        this.render()
      }
      if (now - this.lastCheckAt >= 1000) {
        this.lastCheckAt = now
        this.checkLink(now)
      }
    },

    checkLink(now) {
      if (now - this.lastMessageAt >= QUIET_MS) {
        this.quiet.checks++
        if (!connectStatus()) this.quiet.down++
      }
      if (now - this.lastMessageAt < QUIET_MS || now - this.lastHelloAt < QUIET_MS) return
      this.status = 'Mất tín hiệu, đang nối lại'
      this.render()
      this.hello()
    },

    buzz(kind) {
      if (!kind) return
      try {
        const { CONTINUOUS, PAUSE } = this.vibrator.getType()
        const on = (duration) => ({ type: CONTINUOUS, duration })
        const off = (duration) => ({ type: PAUSE, duration })
        const pattern = {
          1: [on(700)],
          2: [on(450), off(250), on(450)],
          lost: [on(150), off(120), on(150), off(120), on(150), off(120), on(150)],
        }[kind]
        this.vibrator.start(pattern)
      } catch (error) {
        this.error('custom vibration failed', error)
        this.vibrator.start({ mode: VIBRATOR_SCENE_DURATION })
      }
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
      if (msg.method === 'pkt') this.onPacket(msg.params, now)
      else if (msg.method === 'link') {
        this.status = msg.params.ok ? 'Đã nối, chờ gói' : `Lỗi: ${msg.params.error}`
        // Giữ Side Service hoạt động khi chưa có gói nào để xác nhận.
        this.tell({ method: 'alive' })
      }
      this.render()
    },

    onPacket(packet, now) {
      if (!this.counter.receive(packet)) return
      const { run, seq, rx } = this.counter
      const battery = this.battery.getCurrent()
      const params = { run, seq, rx, boot: this.boot, battery }
      if (this.reportLeft > 0) {
        this.reportLeft--
        params.diag = this.report
      }
      this.navigating = Boolean(packet.nav)
      if (packet.nav) {
        // Số đang hiện ngay trước khi gói mới chỉnh lại: so với gói thì biết đồng hồ ước lượng lệch bao nhiêu.
        params.shown = this.tracker.report(now)
        this.tracker.receive(packet.nav, now)
      }
      // Trả lời ngay sau gói, không gửi lẻ lúc khác, để Bluetooth chỉ phải thức theo nhịp cố định.
      this.tell({ method: 'ack', params })
      this.status = `Pin ${battery}%`
    },

    render() {
      if (!this.widgets) return
      if (!this.navigating) {
        const { seq, total, rx, missed } = this.counter
        this.draw('arrow', 'none')
        this.draw('big', String(seq))
        this.draw('road', total ? `nhận ${rx}  mất ${missed}` : '', GREEN)
        this.draw('next', '')
        this.draw('status', this.status, GRAY)
        this.draw('source', '')
        return
      }
      const v = this.tracker.view(Date.now())
      this.draw('source', 'Google Maps')
      this.draw('arrow', v.turn)
      this.draw('big', v.distance, v.lost ? GRAY : WHITE)
      this.draw('road', v.road || NAV_STATUS[v.state] || '', WHITE)
      this.draw('next', v.next ? `Sau đó: ${TURN_NAMES[v.next.t] || ''}` : '')
      if (v.lost) this.draw('status', 'MẤT TÍN HIỆU', RED)
      else this.draw('status', v.left || this.status, GRAY)
    },

    // Chỉ vẽ lại phần thay đổi, vì hàm này chạy 4 lần mỗi giây.
    draw(name, value, color) {
      const key = `${value}|${color}`
      if (this.drawn[name] === key) return
      this.drawn[name] = key
      if (name === 'arrow') this.widgets.arrow.setProperty(prop.SRC, `turn-${value}.png`)
      else {
        const change = { text: value }
        if (color !== undefined) change.color = color
        this.widgets[name].setProperty(prop.MORE, change)
      }
    },

    onDestroy() {
      clearInterval(this.timer)
      this.vibrator.stop()
      resetPageBrightTime()
      resetDropWristScreenOff()
      resetPalmScreenOff()
    },
  }),
)
