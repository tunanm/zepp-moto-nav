// Đếm gói phía đồng hồ.
export class Counter {
  constructor() {
    this.run = 0
    this.seq = 0
    this.total = 0
    this.rx = 0
  }

  /** Trả về false nếu là gói trùng hoặc cũ. */
  receive({ run, seq, total }) {
    if (run !== this.run) {
      this.run = run
      this.seq = 0
      this.rx = 0
    }
    if (seq <= this.seq) return false
    this.seq = seq
    this.total = total
    this.rx++
    return true
  }

  get missed() {
    return this.seq - this.rx
  }
}
