// Chuyển gói từ HTTP server trên điện thoại sang đồng hồ. Giao thức: docs/protocol.md.
// Không gọi thẳng API của Zepp để chạy thử được bằng Node.

export const BASE_URL = 'http://127.0.0.1:47825'

// Dài hơn nhịp thưa nhất (3 giây), nếu không sẽ phải gửi thêm tin `link` giữa hai gói.
const POLL_WAIT_MS = 4000
const FETCH_TIMEOUT_MS = 6000
// Bằng nhịp gửi: báo lỗi dày hơn chỉ làm Bluetooth bận thêm.
const RETRY_MS = 3000
// Đồng hồ im lặng lâu hơn mức này thì ngừng hỏi điện thoại.
const WATCH_IDLE_MS = 30000

const BEAT_MS = 1000
// Nhịp timer trễ hơn mức này nghĩa là chính Side Service bị treo hoặc bị hệ thống làm chậm.
const BEAT_LATE_MS = 2500

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

export class Relay {
  /**
   * @param {object} deps
   * @param {(req: object) => Promise<{status: number, body: unknown}>} deps.fetch
   * @param {(msg: object) => Promise<void>} deps.send gửi sang đồng hồ
   * @param {(text: string) => void} deps.log
   * @param {string} deps.key mã để điện thoại nhận ra Side Service này
   */
  constructor({ fetch, send, log, key, baseUrl = BASE_URL }) {
    this.fetch = fetch
    this.send = send
    this.log = log
    this.key = key
    this.baseUrl = baseUrl
    this.run = 0
    this.seq = 0
    this.sentAt = new Map()
    this.lastWatchAt = 0
    this.polling = false
    this.stopped = false
    // Mã của lần khởi động này: đổi mã nghĩa là Side Service đã bị tắt rồi mở lại.
    this.id = Math.random().toString(36).slice(2, 8)
    this.diag = { start: 1, late: 0, http: 0, error: '', send: 0, idle: 0 }
    this.beatAt = 0
  }

  // Đồng hồ phải gửi tin trước thì chiều ngược lại mới thông, nên vòng lặp chỉ bắt đầu ở đây.
  onWatchMessage(msg) {
    this.lastWatchAt = Date.now()
    if (msg.method === 'ack') this.forwardAck(msg.params)
    if (!this.polling) this.poll()
  }

  stop() {
    this.stopped = true
  }

  async poll() {
    this.polling = true
    this.beatAt = Date.now()
    const beat = setInterval(() => this.beat(), BEAT_MS)
    while (!this.stopped && Date.now() - this.lastWatchAt < WATCH_IDLE_MS) {
      let next
      try {
        next = await this.http('GET', `/v1/next?run=${this.run}&after=${this.seq}&wait=${POLL_WAIT_MS}&key=${this.key}${this.diagQuery()}`)
        this.diag = { start: 0, late: 0, http: 0, error: '', send: 0, idle: 0 }
      } catch (error) {
        this.diag.http++
        this.diag.error = describe(error).replace(/[^A-Za-z0-9]+/g, '_').slice(0, 40)
        this.log(`next failed: ${describe(error)}`)
        this.toWatch({ method: 'link', params: { ok: false, error: describe(error) } })
        await sleep(RETRY_MS)
        continue
      }
      if (this.stopped) break
      if (next.seq > 0) {
        if (next.run !== this.run) this.sentAt.clear()
        this.run = next.run
        this.seq = next.seq
        this.sentAt.set(next.seq, Date.now())
        this.toWatch({ method: 'pkt', params: { run: next.run, seq: next.seq, total: next.total, nav: next.nav } })
      } else {
        this.toWatch({ method: 'link', params: { ok: true } })
      }
    }
    clearInterval(beat)
    if (!this.stopped) this.diag.idle++
    this.polling = false
  }

  beat() {
    const now = Date.now()
    const gap = now - this.beatAt
    if (gap > BEAT_LATE_MS) this.diag.late = Math.max(this.diag.late, gap)
    this.beatAt = now
  }

  /** Chỉ kèm khi có chuyện bất thường. Giữ lại tới khi một yêu cầu thành công. */
  diagQuery() {
    this.beat()
    const { start, late, http, error, send, idle } = this.diag
    if (!start && !late && !http && !send && !idle) return ''
    return `&diag=id-${this.id}.start-${start}.late-${late}.http-${http}.${error || 'ok'}.send-${send}.idle-${idle}`
  }

  async forwardAck({ run, seq, rx, boot, battery, diag, shown }) {
    const sentAt = run === this.run ? this.sentAt.get(seq) : undefined
    for (const old of this.sentAt.keys()) if (old <= seq) this.sentAt.delete(old)
    let body = `key=${this.key}&run=${run}&seq=${seq}&rx=${rx}&boot=${boot}`
    if (battery !== null && battery !== undefined) body += `&battery=${battery}`
    if (shown) body += `&shown=${shown}`
    if (diag) body += `&diag=${diag}`
    if (sentAt !== undefined) body += `&ble=${Date.now() - sentAt}`
    try {
      await this.http('POST', '/v1/ack', body)
    } catch (error) {
      this.log(`ack ${seq} failed: ${describe(error)}`)
    }
  }

  // Không chờ gửi xong: BLE nghẽn không được giữ vòng lấy gói mới.
  toWatch(msg) {
    this.send(msg).catch((error) => {
      this.diag.send++
      this.log(`send ${msg.method} failed: ${describe(error)}`)
    })
  }

  async http(method, path, body) {
    const request = { url: this.baseUrl + path, method }
    if (body !== undefined) {
      request.headers = { 'Content-Type': 'application/x-www-form-urlencoded' }
      request.body = body
    }
    let timer
    const timeout = new Promise((_, reject) => {
      timer = setTimeout(() => reject(new Error('timeout')), FETCH_TIMEOUT_MS)
    })
    try {
      const res = await Promise.race([this.fetch(request), timeout])
      if (res.status === 403) throw new Error('chưa ghép')
      if (res.status !== undefined && res.status !== 200) throw new Error(`http ${res.status}`)
      return typeof res.body === 'string' ? JSON.parse(res.body) : res.body
    } finally {
      clearTimeout(timer)
    }
  }
}

function describe(error) {
  return String((error && error.message) || error).slice(0, 60)
}
