// Catch common forms of answer leakage, including leading questions that repeat a solution.
// This is a conservative check, not a proof that a hint or a citation is correct.
export function revealsAnswer(value) {
  const s = value.normalize('NFKC').replace(/[\s\p{Cf}*_\x60“”‘’'"]/gu, '')
  const result = /(?:答案|结果|正确选项|故选|所以|应选|应该选|正确答案)(?:其实|应当|应该|就|应该要)?(?:是|为|选|等于|:|[A-F](?:选项|[。,.?]|$))|(?:答案|结果|解得|得到|算出|答对了)[+-]?\d|[=<>]|\d\s*%/iu
  const sign = /(?:下方|下边|以下|轴下|上方|上边|以上|轴上|负半轴|正半轴|去程|返程|回程|回去|回来|返回|折返|向左|向右|反向|同向|几何面积|路程|位移|贡献|定积分)[^。!?,;]{0,24}?(?:(?:应|要|须|需|当|作|算|记|加|用|带|给|取|是|为|看成|标成|记成|计入|按)(?:上|成|作|了|为|是)?(?:正|负)(?![负正方向])|[正负]号(?:累计|计算|相加|相减|相抵|抵消))/u
  const operation = /(?:面积|积分|路程|位移)(?:就是|应当|应该|需要|可以|必须|应|要|须|取|为|等于|记作)(?:用|把|将|按)?(?:零|[+-]?\d|两段.{0,5}(?:相加|相减)|终点(?:坐标)?减|绝对值之和)|(?:所以|因此|恰好|刚好|一定|必然)(?:会|能|是)?(?:相互|正负|完全)?抵消/u
  const reversal=/(?:往返|返程|回程|回去|回来|返回|折返|反向|两段|去程)[^。?!]{0,20}(?:方向(?:是|会|为|恰好|正好|变得)?相反|反方向|方向不同)(?:[。!,]|所以|因此|那么|再)/u
  return result.test(s) || sign.test(s) || operation.test(s) || reversal.test(s)
}
