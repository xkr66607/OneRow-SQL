"""Four independent accounts, synthetic campus observations, disposable loopback Studio."""
import re

from playwright.sync_api import expect
from studio_service import StudioUser, studio, layout
from web_harness import scenario, checkpoint

title = "校园食堂错峰试验"
problem = "下课后哪种指引能让首次到店的人更快找到空位？"
photo = "蓝箭头指向二楼，门口计数器登记一楼排队人数。"
clock = "雨天二楼提前关门，两个入口共用一张提示。"
materials = [
    ("小序", "社会学", "访谈", "选择偏好", "三名新生优先选择入口旁的餐线", "熟客会有上次体验", "问卷需区分第一次来和常客。"),
    ("林墨", "视觉传达", "绘图", "图形引导", "红灯下蓝箭头轮廓仍可辨认", "没有测试色觉障碍读者", "实测蓝色与灰色底的明度差。"),
    ("常青", "数学", "计时", "等待时长", "统计进门至找到座位的分钟数", "排除已打包外带的样本", "记录十二名首次到店者的等待时间。"),
    ("陈练", "机械工程", "搭建", "导牌载荷", "记录风口处的导牌偏转角度", "移到二楼后受力不同", "样架在强风下转动了十二度。"),
]
labels = ["专业或学习方向", "我能做什么", "本领域的概念", "材料如何体现它", "何时不再适用"]

with scenario("disciplines") as app, studio(app.base) as (url, code):
    app.redact = True
    hit, see, field = app.hit, app.see, app.field
    pages = [StudioUser(app, url, code).client("major" + str(i), data[0], "本地" + str(i))
             for i, data in enumerate(materials)]
    posts = []
    for p in pages:
        p.on("request", lambda r: posts.append(r.url) if r.method == "POST" else None)

    def use(i, refresh=True):
        app.page = p = pages[i]
        if refresh:
            with p.expect_response(lambda r: r.request.method == "POST" and
                                    r.request.post_data_json.get("action") == "room"):
                hit("刷新房间")
            p.evaluate("new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)))")
        return p

    def offer(i, index=1, first=True):
        if first:
            expect(app.btn("预览我的授权")).to_be_disabled()
            for name, value in zip(labels, materials[i][1:6]):
                field(name).fill(value)
        field("我的材料").select_option(index=index)
        hit("预览我的授权")
        see("本次授权给谁看")
        if first:
            see(materials[i][-1])
        hit("确认授权本轮使用")
        see("已授权本轮使用")

    owner = use(0, False)
    hit("发起共读或分享")
    field("邀请标题").fill(title)
    field("来源与版本").fill("校园观察第二天")
    field("共读正文").fill(photo + "\n" + clock)
    owner.get_by_role("checkbox", name=re.compile("我有权分享")).check()
    hit("创建共读室")
    see(photo)
    hit("跨科协作")
    field("共同问题").fill(problem)
    field("需要的能力").fill("访谈、绘图、计时、照明测试")
    hit("发布共同问题")
    see("去对读写批注")
    hit("成员与邀请")
    field("新成员权限").select_option("edit")
    for i in range(1, 4):
        hit("生成短时邀请码")
        ticket = owner.locator(".studio-code").inner_text()
        guest = use(i, False)
        field("共读邀请码").fill(ticket)
        hit("先看邀请范围")
        see("读 2 段原文")
        assert problem not in guest.locator("body").inner_text()
        hit("核对无误，申请加入")
        see("等待对方核对")
        use(0)
        hit("确认加入")
        expect(owner.locator(".studio-code")).to_have_count(0)
        use(i, False)
        hit("刷新列表")
        guest.locator(".studio-entry").filter(has_text=title).click()
        see(photo)
        hit("跨科协作")
        see(problem)
        expect(app.btn("修改问题与要求")).to_have_count(0)
        use(0)
    hit("跨科协作")
    checkpoint("four isolated sessions, one room, invite preview excluded workshop and only owner can reframe")

    for i, data in enumerate(materials):
        p = use(i)
        hit("去对读写批注")
        p.locator(".studio-line").nth(i % 2).click()
        field("我的批注").fill(data[-1])
        hit("提交批注")
        see(data[-1])
        hit("跨科协作")
        expect(field("我的材料").locator("option")).to_have_count(2)
        offer(i)
    use(0)
    see("4 人授权")
    hit("谁来做")
    see("缺 1 项能力")
    source = owner.locator('.dc-role').filter(has_text='林墨')
    source.locator('summary').first.click()
    expect(source).to_contain_text('红灯下蓝箭头轮廓仍可辨认')
    expect(app.btn("发布待认领分工")).to_be_disabled()
    hit("找联系")
    expect(field("选择两份材料").locator("option")).to_have_count(6)
    field("选择两份材料").select_option(index=0)
    owner.locator(".dc-evidence summary").first.click()
    see(photo)
    expect(owner.locator(".dc-evidence")).to_have_count(2)
    hit("核对第 1 段")
    expect(owner.locator(".studio-quote")).to_have_text(photo)
    hit("跨科协作")
    hit("找联系")
    hit_target = owner.locator(".dc-method").last
    hit_target.click()
    see('试着找反例')
    expect(owner.locator('.dc-guide')).to_contain_text(materials[2][-2])
    field("两条依据怎样联系").fill("把偏好访谈和实际等待按入口分组。")
    expect(app.btn("保存这个方向")).to_be_disabled()
    field("联系何时失效").fill("外带顾客混入后不能比较。")
    hit("保存这个方向")
    see("1 个已存方向")
    layout(app, "paired-skills")
    checkpoint("six choices with real room notes, two concepts and explicit limits, source navigation and one saved direction")

    use(3)
    hit("找联系")
    options = field("选择两份材料").locator("option").all_inner_texts()
    chosen = next(i for i, s in enumerate(options) if "图形引导" in s and "导牌载荷" in s)
    field("选择两份材料").select_option(index=chosen)
    field("两条依据怎样联系").fill("同一图样在风口的偏转可能影响识别。")
    field("联系何时失效").fill("若改成墙面贴纸，就不比较载荷。")
    hit("保存这个方向")
    see("2 个已存方向")
    use(0)
    hit("谁来做")
    hit("发布待认领分工")
    see("认领访谈")
    use(2)
    hit("谁来做")
    hit("认领计时")
    see("完成计时")
    hit("分工")
    see("跨科核对 · 计时")
    see("常青")
    hit("跨科协作")
    hit("谁来做")
    hit("释放计时")
    see("认领计时")
    use(1)
    hit("谁来做")
    hit("认领计时")
    hit("完成计时")
    see("已完成 · 我")
    layout(app, "roles")
    checkpoint("owner released neutral tasks only, another person accepted and finished the released role")

    use(0)
    hit("找联系")
    selected = field("选择两份材料").input_value()
    field("两条依据怎样联系").fill("当前这组的核对草稿")
    use(3)
    hit("对读")
    field("我的批注").fill("换成室内固定牌，改测过道照度。")
    hit("提交批注")
    see("改测过道照度")
    hit("跨科协作")
    hit("修改能力与材料")
    field("我能做什么").fill("照明测试、访谈")
    field("本领域的概念").fill("门口照度")
    field("材料如何体现它").fill("夜间量入口的照度")
    offer(3, 2, False)
    see("1 个已存方向")
    hit("谁来做")
    see("每项都有人自报会做")
    hit("找联系")
    assert "导牌载荷" not in field("选择两份材料").inner_text()
    use(0)
    see("1 个已存方向")
    assert selected != field("选择两份材料").locator("option").first.get_attribute("value")
    expect(field("选择两份材料")).to_have_value(selected)
    expect(field("两条依据怎样联系")).to_have_value("当前这组的核对草稿")
    assert "导牌载荷" not in owner.locator(".dc-desk").inner_text()
    use(2)
    hit("我的材料")
    hit("撤回我的授权")
    see("3 人授权")
    # No manual reload on the observer. Wait for its actual permission poll.
    use(0, False)
    see("0 个已存方向")
    expect(field("选择两份材料").locator("option")).to_have_count(3)
    assert "等待时长" not in owner.locator(".dc-desk").inner_text()
    expect(field("两条依据怎样联系")).to_have_value("")
    hit("谁来做")
    see("缺 1 项能力")
    see("已完成 · 林墨")
    use(1)
    hit("我的材料")
    hit("撤回并删除原批注")
    see("去对读写批注")
    hit("对读")
    assert materials[1][-1] not in pages[1].locator("body").inner_text()
    checkpoint("new material and skill recompute gaps, loss of either authorization removes its directions after polling")

    use(0)
    hit("修改问题与要求")
    field("共同问题").fill("只比较雨天入口")
    field("需要的能力").fill("计时、访谈")
    hit("确认更换问题")
    see("0 人授权")
    hit("找联系")
    see("需要两位成员先授权")
    hit("谁来做")
    see("缺 2 项能力")
    assert '已完成' not in owner.locator('.dc-desk').inner_text()
    hit('分工')
    see("已完成 · 林墨")
    assert posts and all(u == url + "/studio/v1" for u in posts)
    checkpoint("a changed question requires fresh consent, prior work remains independently attributed, no model calls")
    for p in pages:
        p.context.close()
