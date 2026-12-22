"""Offline OCR regression. A virtual camera shows fresh computer-set slides, never a student."""
from difflib import SequenceMatcher
import re
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

# These examples are independent of the recording-recovery fixture. Keep both
# small and large glyphs, dark boards, light slides, and a variable left margin.
slides = [
    ("函数的极限\n自变量的取值\n左右极限相等", 68, False, True),
    ("流动资产\n库存现金\n应收账款", 46, True, False),
    ("操作系统\n资源调度策略\n进程的状态", 37, False, False),
    ("平面图形\n旋转与平移\n三视图的方向", 56, True, True),
    ("矩阵乘法\n交换顺序\n结果可能不同", 74, False, False),
    ("需求曲线\n影响需求量的因素\n商品价格", 43, True, False),
    ("汉语语法\n句子结构\n谓语和宾语", 72, True, False),
    ("角速度\n速度的方向\n向心加速度", 35, False, True),
    ("数列收敛\n单调性\n有界性", 48, False, False),
    ("文献检索\n主题词\n组合查询", 64, True, True),
    ("样本与总体\n抽样方案\n估计误差", 52, False, True),
    ("数据结构\n二叉树\n遍历顺序", 70, True, False),
]

with scenario("video-board") as app:
    ctx = app.browser.new_context(viewport={"width": 1080, "height": 870})
    ctx.grant_permissions(["camera"])
    app.page = p = app.newtab(ctx)
    field, hit, see = app.field, app.hit, app.see
    posts = []
    p.on("request", lambda r: posts.append(r.url) if r.method != "GET" else None)
    p.add_init_script("""
      navigator.mediaDevices.getUserMedia = async o => {
        if(o.audio || !o.video) throw new Error('camera only')
        const c = document.createElement('canvas')
        c.width = 1280
        c.height = 720
        const g = c.getContext('2d')
        window.slide = ([text,size,dark,bold,x]) => {
          g.fillStyle=dark?'#173b36':'#fefefe'
          g.fillRect(0,0,c.width,c.height)
          g.fillStyle=dark?'#f3efe0':'#191919'
          g.font=(bold?'bold ':'')+size+'px sans-serif'
          text.split('\\n').forEach((s,i)=>g.fillText(s,x,[144,338,530][i]))
        }
        window.slide(['',40,false,false,60])
        window.refresh = setInterval(()=>g.fillRect(80,672,32,6),90)
        return c.captureStream(12)
      }
    """)
    app.goto("settings")
    app.wait_offline_ready()
    hit("准备离线包")
    expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(timeout=90000)
    ctx.set_offline(True)
    app.goto("record")
    field("课程或主题").fill("测试投影")
    hit("录视频")
    field("我已确认课堂允许，且相关人员同意本次无声录像").check()
    hit("预览取景")
    hit("开始录像")
    see("正在录像")
    for i, (words, size, dark, bold) in enumerate(slides, 1):
        p.evaluate("x=>window.slide(x)", [words, size, dark, bold, 52+i*8])
        field("课件页").fill(str(i))
        p.wait_for_timeout(500)
        hit("重点")
        see(f"第 {i} 页")
    hit("结束录像")
    see("分段回看")
    p.evaluate("clearInterval(window.refresh)")
    scores = []
    for i, (expected, _, dark, _) in enumerate(slides, 1):
        row = p.locator(".cv-index .cv-card").filter(has_text="重点").filter(has_text=f"第 {i} 页")
        row.click()
        expect(row).to_have_attribute("aria-current", "true")
        hit("本机识别板书")
        candidate = p.locator(".cv-draft p")
        p.wait_for_function("""() =>
          document.querySelector('.cv-draft p') ||
          /对比度不足|没有读清板书/.test(document.body.innerText)
        """, timeout=90000)
        if not candidate.count():
            print("BOARD", i, int(dark), "not legible", flush=True)
            scores.append((dark,0,0))
            continue
        raw = re.sub(r"\s", "", candidate.inner_text())
        exact = sum(1 for line in expected.splitlines() if line in raw)
        ratio = SequenceMatcher(None, re.sub(r"\s", "", expected), raw).ratio()
        scores.append((dark, exact, ratio))
        print("BOARD", i, int(dark), exact, round(ratio, 3), flush=True)
        expect(app.btn("用这一步提问和练习")).to_be_disabled()
        hit("不用这次识别")
    assert not posts, posts
    total = sum(e for _, e, _ in scores)
    for color in (False, True):
        print("DARK" if color else "LIGHT", sum(e for d, e, _ in scores if d == color), "of 18")
    print("MATCHED", total, "of 36 original lines")
    # A synthetic regression check only. OCR output never becomes accepted evidence by default.
    assert sum(r for _, _, r in scores) / len(scores) >= 0.70
    hit("删除这节录像")
    hit("确认删除录像")
    see("不录音，只记问题")
    checkpoint("12 board frames, local-only OCR candidates, no auto adoption or POST")
