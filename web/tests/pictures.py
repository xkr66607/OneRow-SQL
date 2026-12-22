"""Recollect by image colour with no keywords or network, then unlink a course."""
import base64
from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario('pictures') as app:
    ctx = app.study_context(viewport={'width': 362, 'height': 810}, has_touch=True, is_mobile=True)
    app.page = p = app.newtab(ctx)
    hit, field, see, goto = app.hit, app.field, app.see, app.goto
    goto('capture')
    app.wait_offline_ready()
    ctx.set_offline(True)
    sends = []
    ctx.on('request', lambda r: sends.append(r.method) if r.method not in ('GET', 'HEAD') else None)
    for i, (color,title) in enumerate([('#325faa','白鲸引导卡'),('#e34337','燕子回迁'),('#325faa','不许外带'),('#315ec8','边角线')]):
        if i:
            goto('capture')
        buf = p.evaluate("""([color,frame]) => {
            const a = document.createElement("canvas")
            a.width = 320
            a.height = 240
            const c = a.getContext('2d')
            c.fillStyle = color
            c.fillRect(0,0,a.width,a.height)
            c.fillStyle = '#fff'
            if(frame)c.fillRect(9,7,302,226)
            else {
               c.fillRect(45,55,230,12)
               c.fillRect(45,96,172,12)
               c.fillRect(45,137,160,12)
            }
            return a.toDataURL("image/png").split(",")[1]
        }""", [color,i==3])
        field('选择材料').set_input_files(dict(name=f'plate-{i}.png', mimeType='image/png', buffer=base64.b64decode(buf)))
        field('保留原图和圈选位置').set_checked(True)
        field('我的疑问').fill(title)
        field('课程或主题').fill('春季形态学' if i!=1 else '秋季形态学')
        field('仅在本机学习，禁止发送给 AI').set_checked(i==2)
        hit('保存并继续学习')
        p.wait_for_url('**/#/item/*')
        if not i:
            p.locator('.picture-course summary').click()
            field('关联课程名称').fill('春季形态学')
            expect(app.btn('添加关联')).to_be_disabled()
            field('关联课程名称').fill('动物行为')
            hit('添加关联')
            expect(app.btn('移除关联 动物行为')).to_be_visible()
    p.reload()
    goto('recall')
    p.locator('.pr-open').click()
    see('已查 3 张')
    panel=p.locator('.picture-recall')
    expect(panel).not_to_contain_text('不许外带')
    expect(panel).to_contain_text('白鲸引导卡')
    expect(panel).to_contain_text('边角线')
    field('只找可能是蓝色背景的图').check()
    see('1 张符合')
    expect(panel).not_to_contain_text('边角线')
    if not app.record:
        for w in [320,390,768]:
            p.set_viewport_size({'width':w,'height':800})
            assert p.evaluate('document.documentElement.scrollWidth')<=w
        p.set_viewport_size({'width':390,'height':840})
    app.shot('blue')
    hit('红色')
    expect(panel).to_contain_text('燕子回迁')
    expect(panel).not_to_contain_text('白鲸引导卡')
    checkpoint('Offline own blue, red and blue border PNGs, hidden private image, background switch')
    hit('蓝色')
    p.locator('.rf-filter summary').click()
    field('课程包含').fill('动物行为')
    see('1 张符合 · 已查 1 张')
    field('到哪天止').fill('2018-01-01')
    see('当前范围没有可查的图片')
    field('到哪天止').fill('')
    panel.get_by_text('白鲸引导卡',exact=True).click()
    p.locator('.picture-course summary').click()
    hit('移除关联 动物行为')
    expect(app.btn('移除关联 动物行为')).to_have_count(0)
    p.reload()
    goto('recall')
    p.locator('.rf-filter summary').click()
    field('课程包含').fill('动物行为')
    p.locator('.pr-open').click()
    see('当前范围没有可查的图片')
    field('课程包含').fill('春季形态学')
    see('已查 2 张')
    expect(panel).to_contain_text('白鲸引导卡')
    assert not sends and not app.errors,(sends,app.errors)
    checkpoint('Second-course and date filtering, unlink persisted without losing original, no writes')
    ctx.close()
