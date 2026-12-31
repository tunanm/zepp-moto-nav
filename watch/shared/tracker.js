// Từ các gói 3 giây một lần, tính xem đồng hồ phải hiện gì và rung lúc nào ở giữa hai gói.
// Không gọi API của Zepp để chạy thử được bằng Node.

// Im lặng quá mức này thì báo mất tín hiệu.
export const LOST_MS = 10000
// Quá mức này thì số mét ước lượng không còn đáng tin, ẩn đi.
export const HIDE_MS = 40000
const NEAR = 50
const FAR = 200

export class Tracker {
  constructor() {
    this.nav = null
    this.at = 0
    this.step = 0
    this.stepD = 0
    // Mốc đã rung của khúc rẽ hiện tại.
    this.fired = {}
    this.lost = false
    this.events = []
  }

  /** Gói mới từ điện thoại. */
  receive(nav, now) {
    this.nav = nav
    this.at = now
    this.lost = false
    if (nav.st !== 'go') return
    if (nav.i !== this.step) {
      this.step = nav.i
      // Khúc rẽ hiện ra khi đã ở trong 200 m thì bỏ mốc 200, chỉ còn mốc 50.
      this.fired = { far: nav.d < FAR }
    }
  }

  /** Số mét ước lượng lúc này, null nếu không có khúc rẽ. */
  meters(now) {
    if (!this.nav || this.nav.st !== 'go' || this.nav.d === undefined) return null
    return Math.max(0, Math.round(this.nav.d - (this.nav.v * (now - this.at)) / 1000))
  }

  /**
   * Gọi vài lần mỗi giây. Trả về số lần rung: 1, 2, 'lost', hoặc 0.
   * Mốc nào rung ở mét bao nhiêu được giữ lại để báo về điện thoại.
   */
  tick(now) {
    if (!this.nav || this.nav.st === 'end') return 0
    const silent = now - this.at
    if (silent >= LOST_MS && !this.lost) {
      this.lost = true
      this.events.push(`lost-${silent}`)
      return 'lost'
    }
    const d = this.meters(now)
    if (d === null || this.nav.q || silent >= HIDE_MS) return 0
    if (d <= NEAR && !this.fired.near) {
      this.fired = { far: true, near: true }
      this.events.push(`b2-${this.step}-${d}`)
      return 2
    }
    if (d <= FAR && !this.fired.far) {
      this.fired.far = true
      this.events.push(`b1-${this.step}-${d}`)
      return 1
    }
    return 0
  }

  /** Những gì cần vẽ. */
  view(now) {
    const { nav } = this
    if (!nav) return { turn: 'none', distance: '', road: '', next: null, state: 'wait', lost: false }
    const silent = now - this.at
    const lost = silent >= LOST_MS
    const d = this.meters(now)
    return {
      state: nav.st,
      lost,
      turn: nav.st === 'go' ? nav.t : nav.st === 'end' ? 'd' : 'none',
      distance: d === null || silent >= HIDE_MS ? '' : (lost ? '~' : '') + format(d),
      road: nav.st === 'go' ? (nav.x ? `Lối ra ${nav.x}` + (nav.r ? ` · ${nav.r}` : '') : nav.r || '') : '',
      next: nav.st === 'go' && nav.n ? nav.n : null,
      left: nav.st === 'go' && nav.D !== undefined ? `${format(nav.D)} · ${Math.ceil((nav.T || 0) / 60)} phút` : '',
    }
  }

  /** Mốc rung từ lần báo trước, kèm số mét đang hiện. Chỉ dùng ký tự điện thoại chấp nhận. */
  report(now) {
    const d = this.meters(now)
    const text = [`d-${d === null ? 'x' : d}`, ...this.events].join('.').slice(0, 160)
    this.events = []
    return text
  }
}

/** Làm tròn như biển báo để số không nhảy liên tục. */
export function format(m) {
  if (m >= 1000) return `${(m / 1000).toFixed(1).replace('.', ',')} km`
  if (m >= 100) return `${Math.round(m / 10) * 10} m`
  return `${Math.round(m / 5) * 5} m`
}
