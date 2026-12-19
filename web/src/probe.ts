// Only classroom arithmetic. The parser accepts a single variable and bounded
// integer powers. No dynamic evaluation, network access or floating-point ties.
class Fraction {
  readonly a: bigint
  readonly b: bigint
  constructor(a: bigint, b = 1n) {
    if (!b) throw new RangeError('分母为零')
    if (a.toString().length > 96 || b.toString().length > 96) throw Error('数字太大')
    this.a = b < 0n ? -a : a
    this.b = b < 0n ? -b : b
  }
  apply(op: string, y: Fraction): Fraction {
    if (op === '*') return new Fraction(this.a * y.a, this.b * y.b)
    if (op === '/') return new Fraction(this.a * y.b, this.b * y.a)
    return new Fraction(this.a * y.b + (op === '+' ? 1n : -1n) * this.b * y.a, this.b * y.b)
  }
  power(n: bigint) {
    if (n === 0n && this.a === 0n) throw new RangeError('零的零次方')
    return new Fraction(this.a ** n, this.b ** n)
  }
  same(other: Fraction) {
    return this.a * other.b === other.a * this.b
  }
  label() {
    let a = this.a < 0n ? -this.a : this.a,
      b = this.b
    while (b) {
      const rem = a % b
      a = b
      b = rem
    }
    return String(this.a / a) + (this.b === a ? '' : '/' + String(this.b / a))
  }
}
type Formula = (x: bigint) => Fraction
function formula(expr: string): Formula {
  const text = expr.replace(/([0-9]|\))(?=x|\()/g, '$1*').replace(/x\(/g, 'x*(')
  let i = 0
  function sum(): Formula {
    let value = product()
    while (text[i] === '+' || text[i] === '-') {
      const left: Formula = value,
        op = text[i++],
        right = product()
      value = (x) => left(x).apply(op, right(x))
    }
    return value
  }
  function product(): Formula {
    let value = unit()
    while (text[i] === '*' || text[i] === '/') {
      const left: Formula = value,
        op = text[i++],
        right = unit()
      value = (x) => left(x).apply(op, right(x))
    }
    return value
  }
  function unit(): Formula {
    const sign = text[i] === '-' || text[i] === '+' ? text[i++] : undefined
    let base: Formula
    if (text[i] === '(') {
      i++
      base = sum()
      if (text[i++] !== ')') throw Error()
    } else if (text[i] === 'x') {
      i++
      base = (x) => new Fraction(x)
    } else {
      const num = text.slice(i).match(/^\d{1,8}(?:\.\d{1,5})?/)?.[0]
      if (!num) throw Error()
      i += num.length
      const n = new Fraction(
        BigInt(num.replace('.', '')),
        10n ** BigInt(num.split('.')[1]?.length || 0),
      )
      base = () => n
    }
    let power = 1n
    if (text[i] === '^') {
      i++
      if (!/^[0-6]$/.test(text[i] ?? '')) throw Error()
      power = BigInt(text[i++])
    }
    return (x) => {
      const y = base(x).power(power)
      return sign === '-' ? new Fraction(-y.a, y.b) : y
    }
  }
  const run = sum()
  if (i !== text.length) throw Error()
  return run
}
function value(expr: Formula, x: bigint) {
  try {
    return expr(x)
  } catch (error) {
    if (error instanceof RangeError) return null
    throw error
  }
}
export function probe(raw: string) {
  const input = raw
    .replace(/²/g, '^2')
    .replace(/³/g, '^3')
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[×·]/g, '*')
    .replace(/÷/g, '/')
    .replace(/−/g, '-')
  const error = {
    title: '暂不能检验',
    detail: '请输入一行等式，只用整数、小数、x、括号、+ − × ÷ 和 0 到 6 次幂。每个分母用括号标清。',
  }
  if (input.length > 100 || /\d\s+\d/.test(input)) return error
  const sides = input.replace(/\s/g, '').split('=')
  if (sides.length !== 2) return error
  try {
    const [l, r] = sides.map(formula)
    const variable = input.includes('x')
    let hole = '',
      miss = '',
      count = 0
    for (const n of variable ? [0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5] : [0]) {
      const a = value(l, BigInt(n)),
        b = value(r, BigInt(n)),
        where = variable ? '代入 x = ' + n + '，' : ''
      if (a === null || b === null) {
        if (!hole)
          hole =
            where + (a === null && b === null ? '两边' : a === null ? '左边' : '右边') + '无定义。'
        continue
      }
      count++
      if (!a.same(b) && !miss) miss = where + '左边为 ' + a.label() + '，右边为 ' + b.label() + '。'
    }
    if (miss) return { title: variable ? '找到一处不相等' : '计算不相等', detail: miss + hole }
    if (hole)
      return {
        title: '先限定取值范围',
        detail: hole + '请核对原式的限制，不要把这一步当作恒等证明。',
      }
    if (!variable) return { title: '这一步数值相等', detail: '两边都等于 ' + l(0n).label() + '。' }
    return {
      title: '本次试算未见差异',
      detail: '检查了 ' + count + ' 个整数。有限次试算不能证明恒等，也没有排除其他取值无定义。',
    }
  } catch {
    return error
  }
}
