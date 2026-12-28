// Chuyển gói từ HTTP server trên điện thoại sang đồng hồ. Giao thức: docs/protocol.md.
// Không gọi thẳng API của Zepp để chạy thử được bằng Node.

export const BASE_URL = 'http://127.0.0.1:47825'

const POLL_WAIT_MS = 5000
const FETCH_TIMEOUT_MS = 9000
const RETRY_MS = 1000
// Đồng hồ im lặng lâu hơn mức này thì ngừng hỏi điện thoại.
const WATCH_IDLE_MS = 30000

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

export class Relay {
  /**
   * @param {object} deps
   * @param {(req: object) => Promise<{status: number, body: unknown}>} deps.fetch
   * @param {(msg: object) => Promise<void>} deps.send gửi sang đồng hồ
   * @param {(text: string) => void} deps.log
   */
  constructor({ fetch, send, log, baseUrl = BASE_URL }) {
    this.fetch = fetch
    this.send = send
    this.log = log
    this.baseUrl = baseUrl
    this.run = 0
    this.seq = 0
    this.sentAt = new Map()
    this.lastWatchAt = 0
    this.polling = false
    this.stopped = false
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
    while (!this.stopped && Date.now() - this.lastWatchAt < WATCH_IDLE_MS) {
      let next
      try {
        next = await this.http('GET', `/v1/next?run=${this.run}&after=${this.seq}&wait=${POLL_WAIT_MS}`)
      } catch (error) {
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
        this.toWatch({ method: 'pkt', params: { run: next.run, seq: next.seq, total: next.total } })
      } else {
        this.toWatch({ method: 'link', params: { ok: true } })
      }
    }
    this.polling = false
  }

  async forwardAck({ run, seq, rx, boot, battery }) {
    const sentAt = run === this.run ? this.sentAt.get(seq) : undefined
    for (const old of this.sentAt.keys()) if (old <= seq) this.sentAt.delete(old)
    let body = `run=${run}&seq=${seq}&rx=${rx}&boot=${boot}`
    if (battery !== null && battery !== undefined) body += `&battery=${battery}`
    if (sentAt !== undefined) body += `&ble=${Date.now() - sentAt}`
    try {
      await this.http('POST', '/v1/ack', body)
    } catch (error) {
      this.log(`ack ${seq} failed: ${describe(error)}`)
    }
  }

  // Không chờ gửi xong: BLE nghẽn không được giữ vòng lấy gói mới.
  toWatch(msg) {
    this.send(msg).catch((error) => this.log(`send ${msg.method} failed: ${describe(error)}`))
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
