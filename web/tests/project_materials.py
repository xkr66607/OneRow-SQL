"""Independent offline replay with alternate CSV delimiters and nonuniform gray targets."""
import base64
import re
import zipfile

from playwright.sync_api import expect
from web_harness import scenario, checkpoint


FIRST = """编号,类别,交易日期,费用,方向
H1,会务,2027-11-01,18.60,付
H2,交通,2027-11-02,4.31,付
H3,会务,2027-11-03,5.09,退
H2,交通,2027-11-02,4.31,付
H4,会务,2027-12-01,11.52,付"""
NEXT = """amount;date;category;ticket
8.99;2028-01-17;维修;W9
2.45;2028-01-23;材料;Q2
-1.34;2028-01-25;维修;W10
2.45;2028-01-23;材料;Q2
92;2028-01-45;材料;Q4
16;2028-01-07;税费;X
26;2028-01-09;税费;X"""


with scenario("project_materials") as app:
    context = app.browser.new_context(
        viewport={"width": 360, "height": 820}, has_touch=True, accept_downloads=True
    )
    app.page = p = app.newtab(context)
    hit, field, see = app.hit, app.field, app.see
    sends = []
    context.on("request", lambda r: sends.append(r.url) if r.method not in ("GET", "HEAD") else None)
    app.goto("paths/works")
    app.wait_offline_ready()
    context.set_offline(True)

    def load(contents, name):
        field("选择脱敏表").set_input_files(
            dict(name=name, mimeType="text/csv", buffer=contents.encode("utf-8"))
        )
        expect(field("粘贴或修改表格")).to_have_value(contents)
        hit("读取表格")

    def run(expression, expected):
        field("Python 筛选条件").fill(expression)
        field("预测合计（元）").fill(expected)
        hit("运行并保存")
        expect(p.locator(".pj-total")).to_have_text("¥ " + expected)

    def pause_and_return(course, source):
        hit("调整计划")
        field("改用教材或视频").fill(source)
        hit("暂停一周")
        see("预览本课日程")
        hit("确认调整")
        see("课程已暂停至")
        p.reload()
        hit("继续" + course)
        see("课程已暂停至")
        hit("预览恢复安排")
        expect(field("改用教材或视频")).to_have_value(source)
        hit("今天继续")
        hit("确认调整")
        see(source)

    def package():
        p.once("dialog", lambda dialog: dialog.accept())
        with p.expect_download() as result:
            hit("另存含材料的作品包")
        return zipfile.ZipFile(result.value.path())

    field("一句话学习目标").fill("我想每天25分钟学 Python 做报表")
    hit("现在开课 · Python 费用月报")
    see("25 分钟 / 天")
    load(FIRST, "nov.csv")
    run("r['category'] == '交通'", "4.31")
    field("说明依据").fill("交通凭证重复，保留一条。")
    hit("提交本节作品")
    hit("进入下一节")
    pause_and_return("月报课", "新讲义第 46 页")
    run("r['month'] == '2027-11' and r['cents'] > 0", "22.91")
    see("第 4 行漏算")
    run("r['month'] == '2027-11'", "17.82")
    see("差额 -5.09 元")
    field("说明依据").fill("十一月净额含第四行会务退款。")
    hit("提交本节作品")
    hit("进入下一节")
    checkpoint("own first table, paused route, one condition changed and missing refund -5.09")
    load(NEXT, "jan.csv")
    run("r['month'] == '2028-01'", "10.10")
    p.get_by_text("在自己的 Python 中复算", exact=True).click()
    with p.expect_download() as download:
        hit("另存复算脚本")
    script = download.value.path().read_text(encoding="utf8")
    assert '"line":2' in script and '"line":7' not in script
    (app.out / "second-replay.py").write_text(script, encoding="utf8")
    field("说明依据").fill("排除错误日期与同凭证不同金额，保留一笔材料。")
    hit("提交本节作品")
    see("自带材料 · 未看提示 · 首次核算 · 预测相符")
    hit("留在这里复查")
    hit("我的作品 3")
    p.locator("summary").filter(has_text="换表交一份月报").click()
    see("计入原表第 2、3、4 行")
    hit("按交卷原表逐行回放")
    trace = p.get_by_role("dialog").locator(".pj-trace")
    expect(trace).to_contain_text("amount = 8.99")
    for message in ["category = 材料", "amount = -1.34", "重复第 3 行", "无效日期", "整组待核", "整组待核"]:
        p.get_by_role("dialog").get_by_role("button",name="下一步",exact=True).click()
        expect(trace).to_contain_text(message)
    app.shot("different-ticket")
    with package() as archive:
        assert archive.read("交卷原表.txt").decode() == NEXT
        assert "合计 10.10 元" in archive.read("学习记录.txt").decode()
    p.keyboard.press("Escape")
    checkpoint("semicolon CSV, English headers, bad date and both conflicting rows excluded from 10.10")
    hit("两门课")

    def target(label, value, global_value):
        content = p.evaluate("""level=>{
            const c=document.createElement('canvas')
            c.width=320
            c.height=216
            const ctx=c.getContext('2d')
            ctx.fillStyle='rgb(44,44,44)'
            ctx.fillRect(0,0,c.width,c.height)
            ctx.fillStyle='rgb('+[level,level,level].join(',')+')'
            ctx.fillRect(80,54,160,108)
            return c.toDataURL('image/png').split(',')[1]
        }""", value)
        field("选择"+label).set_input_files(dict(
            name=label+".png", mimeType="image/png", buffer=base64.b64decode(content)
        ))
        hit("标记"+label+"的主体位置")
        measured = p.locator(".pj-frame").filter(has_text=label)
        expect(measured).to_contain_text(f"局部 {value} / 全图")
        # Browsers apply their own downsampling filter at the panel boundary.
        whole = int(re.search(r"全图 (\d+)", measured.inner_text())[1])
        assert abs(whole-global_value) <= 1, (whole, global_value)

    field("一句话学习目标").fill("每天25分钟用手机学摄影")
    hit("现在开课 · 手机人像组照")
    target("第一版", 148, 70)
    field("我的取舍").fill("将灰卡中心对准画面中心。")
    hit("提交本节作品")
    hit("进入下一节")
    pause_and_return("摄影课", "摄影课练习册第 19 页")
    target("第二版", 88, 55)
    see("不可比")
    compare = field("机位、主体位置与曝光已核对，两处标记可比")
    compare.check()
    see("局部亮度 -60")
    hit("标记第二版的主体位置")
    expect(compare).not_to_be_checked()
    see("不可比")
    compare.check()
    see("局部亮度 -60")
    field("我的取舍").fill("灰卡中心变暗 60，背景光照未变。")
    hit("提交本节作品")
    hit("进入下一节")
    checkpoint("independent second route, changed source, explicit comparability reset after marking")
    compare.check()
    field("让第二版排在前面").check()
    field("组照名字").fill("从暗到亮")
    field("我的取舍").fill("先看低亮度版，再看高亮度版。")
    hit("保存照片草稿")
    see("当前照片已与本机草稿一致")
    p.reload()
    hit("继续摄影课")
    expect(field("组照名字")).to_have_value("从暗到亮")
    expect(compare).to_be_checked()
    hit("保存组照与说明")
    see("从暗到亮 · B → A")
    hit("留在这里复查")
    hit("我的作品 3")
    p.locator("summary").filter(has_text="从暗到亮").click()
    app.shot("nonuniform-targets")
    with package() as archive:
        note = archive.read("学习记录.txt").decode()
        assert "局部亮度 -60" in note and "独立选点" in note and "B → A" in note
        assert "新讲义第 46 页" not in note
        for i, expected in enumerate([88, 148], 1):
            uri = "data:image/jpeg;base64,"+base64.b64encode(archive.read(f"照片{i}.jpg")).decode()
            center = p.evaluate("""async uri=>{
                const image=new Image()
                image.src=uri
                await image.decode()
                const ctx=document.createElement('canvas').getContext('2d')
                ctx.drawImage(image,0,0)
                return ctx.getImageData(image.width>>1,image.height>>1,1,1).data[0]
            }""", uri)
            assert abs(center-expected) <= 2, (i, center, expected)
    assert not sends, sends
    checkpoint("restored independent album, exported pixels verify image order and no writes to server")
