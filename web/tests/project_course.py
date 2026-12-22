"""Fresh, synthetic worksheets and locally drawn exposure targets only."""
import base64
import zipfile
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

first = (
    "入账日期,实际支付,项目,流水号,收支\n"
    "2024/2/29,7.05,材料,L9,付\n\n"
    "2024/2/29,7.05,材料,L9,付\n"
    "2024/2/29,1.10,材料,L10,退款\n"
    "2024/2/27,2.25,差旅,L11,付\n"
    "2024/2/30,4,材料,L12,付\n"
    "2024/3/1,88,材料,L13,付"
)
transfer = (
    "科目\t日期\t金额\t编号\n"
    "纸张\t2025.7.8\t6.07\tA\n"
    "纸张\t2025.7.9\t-1.11\tB\n"
    "装订\t2025.7.10\t2.20\tC\n"
    "装订\t2025.7.10\t2.20\tC\n"
    "差旅\t2025.8.1\t30\tD"
)

def exposure_target(page, level):
    data = page.evaluate("""v => {
      const canvas=document.createElement('canvas')
      canvas.width=260; canvas.height=200
      const ctx=canvas.getContext('2d')
      ctx.fillStyle='rgb('+[v,v,v].join(',')+')'
      ctx.fillRect(0,0,260,200)
      return canvas.toDataURL('image/png').split(',')[1]
    }""", level)
    return dict(name=f"target-{level}.png", mimeType="image/png", buffer=base64.b64decode(data))

def cipher_info(page):
    return page.evaluate("""async () => {
        const db=await new Promise((ok,fail)=>{
          const req=indexedDB.open('shiwen-projects-1:'+new URL('./',location.href).pathname)
          req.onsuccess=()=>ok(req.result)
          req.onerror=fail
        })
        const rows=await new Promise((ok,fail)=>{
          const r=db.transaction('private').objectStore('private').getAll()
          r.onsuccess=()=>ok(r.result)
          r.onerror=fail
        })
        db.close()
        return rows.map(x=>[x.key.extractable,x.key.algorithm.name,x.bytes.byteLength>0,
          !new TextDecoder().decode(x.bytes).includes('L13')])
    }""")

with scenario("project_course") as app:
    ctx=app.study_context(viewport={"width":390,"height":844},has_touch=True,accept_downloads=True)
    app.page=p=app.newtab(ctx)
    hit,field,goto,see=app.hit,app.field,app.goto,app.see
    net=[]
    ctx.on("request",lambda r:net.append(r.url) if r.method not in ("GET","HEAD") else None)
    goto("today")
    app.wait_offline_ready()
    ctx.set_offline(True)
    goto("paths")
    hit("从目标开始")
    goal="会计学生零基础每天一小时学 Python 处理费用"
    field("我想做到").fill(goal)
    hit("用这句话开课 · Python 费用月报")
    hit("现在开课 · Python 费用月报")
    see("60 分钟 / 天")
    app.shot("lesson-start")
    field("选择脱敏表").set_input_files(dict(name="my.csv",mimeType="text/csv",buffer=first.encode("utf-8")))
    expect(field("粘贴或修改表格")).to_have_value(first)
    hit("读取表格")
    field("预测合计（元）").fill("93.95")
    hit("运行并保存")
    see("请把原表中的日期、金额和类别三列选全")
    hit("按这张表给一条提示")
    see("请把原表中的日期、金额和类别三列选全")
    expect(field("Python 筛选条件")).to_have_value("")
    field("金额").select_option(label="实际支付")
    hit("改成整数分相加")
    see("按整数分相加，得到 14.10 元")
    field("Python 筛选条件").fill('r["category"] ==')
    hit("保存编程草稿")
    see("本节条件、预测和说明已保存在本机")
    p.reload()
    hit("继续月报课")
    expect(field("预测合计（元）")).to_have_value("93.95")
    expect(field("Python 筛选条件")).to_have_value('r["category"] ==')
    expect(field("金额")).to_have_value("实际支付")
    expect(p.locator(".pj-total")).to_have_count(0)
    field("Python 筛选条件").fill("len(rows)")
    hit("运行并保存")
    see("仅支持")
    hit("按这张表给一条提示")
    expect(field("Python 筛选条件")).to_have_value('r["category"] == "材料"')
    hit("运行并保存")
    see("¥ 93.95")
    hit("第一条待核记录")
    expect(p.locator(".pj-trace b")).to_contain_text("空行")
    hit("下一步")
    expect(p.locator(".pj-trace b")).to_contain_text("重复第 2 行")
    hit("下一步")
    expect(p.locator(".pj-trace b")).to_contain_text("退款按负值")
    hit("上一步")
    field("说明依据").fill("材料跨两月，去重后退款记负。")
    hit("保存依据到草稿")
    see("本节条件、预测和说明已保存在本机")
    p.reload()
    hit("继续月报课")
    expect(field("说明依据")).to_have_value("材料跨两月，去重后退款记负。")
    checkpoint("resume unfinished expression, prediction, custom mapping and explanation without unsolicited execution")
    hit("提交本节作品")
    see("自带材料 · 看过提示")
    hit("进入下一节")
    see("月末查漏与对账")
    checkpoint("own file, custom mapping, rejected untrusted expression, original lines, assistance recorded")
    formula='r["month"] == "2024-02"'
    def run(code,guess,total):
        field("Python 筛选条件").fill(code)
        field("预测合计（元）").fill(guess)
        hit("运行并保存")
        expect(p.locator(".pj-total")).to_have_text("¥ "+total)
    run(formula+' and r["cents"] > 0',"9.30","9.30")
    see("第 5 行漏算")
    run(formula,"8.20","8.20")
    see("首处第 5 行")
    see("只改了筛选条件")
    field("回放第几次").select_option(value="1")
    expect(p.locator(".pj-total")).to_have_text("¥ 9.30")
    field("回放第几次").select_option(value="2")
    expect(p.locator(".pj-total")).to_have_text("¥ 8.20")
    p.get_by_text("在自己的 Python 中复算",exact=True).click()
    with p.expect_download() as download:
        hit("另存复算脚本")
    py=download.value.path().read_text(encoding="utf-8")
    assert 'if r["month"] == "2024-02"' in py and '"line":5' in py and "实际支付" not in py
    assert "groups.get(key, 0)" in py
    # Store only the synthetic fixture. No student code is executed here.
    (app.out/"fixture.py").write_text(py,encoding="utf-8")
    app.shot("ledger-trace")
    field("说明依据").fill("仅二月，原第 5 行抵扣 110 分。")
    hit("提交本节作品")
    see("未看提示")
    hit("进入下一节")
    checkpoint("paired runs, missed refund, replay, exported normalized rows")
    field("粘贴或修改表格").fill(transfer)
    hit("读取表格")
    run('r["month"] == "2025-07"',"7.16","7.16")
    field("说明依据").fill("按编号去重，有退款。")
    hit("提交本节作品")
    see("自带材料 · 未看提示 · 首次核算 · 预测相符")
    hit("留在这里复查")
    hit("调整计划")
    field("改用教材或视频").fill("自带教材 第 28 页")
    hit("暂停一周")
    see("预览本课日程")
    hit("确认调整")
    see("课程已暂停至")
    hit("只有八分钟")
    field("我的数字答案").fill("17")
    hit("核对并保存")
    see("这次相符")
    hit("回到原项目")
    assert cipher_info(p)==[[False,"AES-GCM",True,True]]
    assert "L13" not in p.evaluate("JSON.stringify(localStorage)") and "L13" not in p.url
    assert goal not in p.url
    p.reload()
    hit("继续月报课")
    see("课程已暂停至")
    hit("预览恢复安排")
    expect(field("改用教材或视频")).to_have_value("自带教材 第 28 页")
    hit("今天继续")
    hit("确认调整")
    see("¥ 7.16")
    hit("我的作品 4")
    p.locator("summary").filter(has_text="换表交一份月报").click()
    see("合计 7.16 元")
    hit("按交卷原表逐行回放")
    expect(p.get_by_role("dialog").locator(".pj-trace")).to_contain_text("科目 = 纸张")
    with p.expect_download() as record:
        hit("另存明文记录")
    note=record.value.path().read_text(encoding="utf-8")
    assert "计入原表第 2、3、4 行" in note and transfer not in note
    warnings,downloads=[],[]
    p.on("download",lambda f:downloads.append(f.suggested_filename))
    def cancel_export(d):
        warnings.append(d.message)
        d.dismiss()
    p.once("dialog",cancel_export)
    hit("另存含材料的作品包")
    assert "交卷原表全文（包含未计入的行）" in warnings[-1] and not downloads
    p.once("dialog",lambda d:d.accept())
    with p.expect_download() as package:
        hit("另存含材料的作品包")
    with zipfile.ZipFile(package.value.path()) as archive:
        assert archive.namelist()==["学习记录.txt","交卷原表.txt"]
        assert archive.read("交卷原表.txt").decode()==transfer
        assert archive.read("学习记录.txt").decode()==note
    p.keyboard.press("Escape")
    hit("修改或换表")
    field("粘贴或修改表格").fill("日期,金额,类别\n2025/7/1,4.00,新材料")
    hit("读取表格")
    hit("确认换表")
    see("1 条原始记录")
    hit("我的作品 4")
    p.locator("summary").filter(has_text="换表交一份月报").click()
    hit("按交卷原表逐行回放")
    expect(p.get_by_role("dialog").locator(".pj-trace")).to_contain_text("科目 = 纸张")
    p.keyboard.press("Escape")
    checkpoint("submitted work retains the original source after working table replacement; exported text excludes raw rows")
    checkpoint("different TSV, transfer report, plan preview, eight-minute practice, encrypted reload")
    hit("两门课")
    field("一句话学习目标").fill("每天四十分钟用手机学人像摄影")
    hit("现在开课 · 手机人像组照")
    see("40 分钟 / 天")
    hit("这节已会，跳过")
    hit("确认跳过")
    see("保持机位，改变光线")
    p.locator(".pj-side li button").first.click()
    a=exposure_target(p,40)
    b=exposure_target(p,95)
    field("选择第一版").set_input_files(a)
    marker=app.btn("标记第一版的主体位置")
    marker.click(position={"x":110,"y":58})
    see("局部 40 / 全图 40")
    field("我的取舍").fill("眼睛离上横线很近。")
    hit("提交本节作品")
    hit("进入下一节")
    field("选择第二版").set_input_files(a)
    see("这两版相同")
    field("选择第二版").set_input_files(b)
    app.btn("标记第二版的主体位置").click(position={"x":90,"y":68})
    see("不可比")
    field("机位、主体位置与曝光已核对，两处标记可比").check()
    see("局部亮度 +55")
    field("我的取舍").fill("测试图 B 的亮度提高了 55。")
    hit("提交本节作品")
    hit("进入下一节")
    field("让第二版排在前面").check()
    field("组照名字").fill("两次采样")
    field("我的取舍").fill("先亮后暗，保留拍摄取舍。")
    hit("保存照片草稿")
    see("当前照片已与本机草稿一致")
    p.reload()
    hit("继续摄影课")
    expect(field("组照名字")).to_have_value("两次采样")
    expect(field("我的取舍")).to_have_value("先亮后暗，保留拍摄取舍。")
    expect(field("让第二版排在前面")).to_be_checked()
    hit("保存组照与说明")
    see("两次采样 · B → A")
    hit("留在这里复查")
    hit("我的作品 3")
    p.locator("summary").filter(has_text="两次采样").click()
    expect(p.locator(".pj-photos img:visible")).to_have_count(2)
    assert p.locator(".pj-photos img:visible").evaluate_all("(imgs)=>imgs.every(i=>i.naturalWidth>0 && i.naturalWidth<=264)")
    p.once("dialog",cancel_export)
    hit("另存含材料的作品包")
    assert "交卷照片缩略图" in warnings[-1]
    p.once("dialog",lambda d:d.accept())
    with p.expect_download() as package:
        hit("另存含材料的作品包")
    assert downloads==["实作课作品.zip","实作课作品.zip"]
    with zipfile.ZipFile(package.value.path()) as archive:
        assert archive.namelist()==["学习记录.txt","照片1.jpg","照片2.jpg"]
        assert "B → A" in archive.read("学习记录.txt").decode()
        for i in [1,2]:
            encoded=p.locator(".pj-photos img:visible").nth(i-1).get_attribute("src")
            assert archive.read(f"照片{i}.jpg")==base64.b64decode(encoded.split(",")[1])
    checkpoint("opt-in ZIP has only the selected worksheet or ordered submission thumbnails and record")
    p.once("dialog",lambda d:d.accept())
    hit("删除这一版作品")
    expect(p.locator("summary").filter(has_text="两次采样")).to_have_count(0)
    p.keyboard.press("Escape")
    see("我的作品 2")
    app.shot("portrait-phone")
    if not app.record:
        p.set_viewport_size({"width":1280,"height":880})
        app.shot("portrait-wide")
        for width in [320,390,768,960,1280]:
            p.set_viewport_size({"width":width,"height":900})
            assert p.evaluate("document.documentElement.scrollWidth <= innerWidth+1"),width
    checkpoint("image import, skipped/reopened stage, marked pixels, invalid comparison, ordered album")
    goto("portfolio")
    see("没有对应经历")
    hit("补录成果")
    expect(field("关联本机记录").locator("option")).to_have_count(1)
    field("成果名称").fill("独立口述说明")
    field("能力").fill("概括")
    field("学期").fill("2025 秋")
    field("我做了什么").fill("按公开要求口述反思")
    field("我在线下保留了本人有权使用的证明").check()
    hit("保存成果")
    field("选入").check()
    hit("预览所选 1 条")
    p.get_by_label("简历节选", exact=False).uncheck()
    with p.expect_download() as folio:
        hit("下载个人档案")
    text=folio.value.path().read_text(encoding="utf-8")
    assert "独立口述说明" in text
    for fragment in ["纸张","实际支付","L13","两次采样","A210","data:image","局部亮度",goal]:
        assert fragment not in text
    hit("关闭")
    field("选择档案文件").set_input_files(dict(name="wrong.swfolio",mimeType="application/octet-stream",buffer=package.value.path().read_bytes()))
    see("无法读入")
    checkpoint("private thumbnails and original table absent from personal portfolio options and file; rejects renamed ZIP")
    goto("paths/works")
    hit("继续摄影课")
    see("局部 95 / 全图 95")
    other=app.newtab(ctx)
    other.goto(app.base+"#/paths/works")
    other.get_by_role("button",name="继续摄影课").click()
    other.get_by_role("button",name="调整计划").click()
    hit("删除本机课程")
    hit("确认删除本课")
    see("开始摄影课")
    other.get_by_role("button",name="确认调整").click()
    expect(other.get_by_text("另一页已修改",exact=False).first).to_be_attached()
    other.close()
    p.reload()
    hit("继续月报课")
    see("1 条原始记录")
    hit("删除本机课程")
    hit("确认删除本课")
    see("开始月报课")
    assert cipher_info(p)==[]
    assert not net,net
    checkpoint("cross-tab stale write rejected, separate deletion, no POST offline")
