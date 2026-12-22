"""Build an original pair and open the idea editor through the normal UI."""


def ideas(app, mark):
    page = app.page
    hit, field = app.hit, app.field
    app.goto("projects")
    page.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill("入口指引" + mark)
    hit("导入两篇原文")
    for tag, text in (("甲", "旧笔记提到有同学晚间排队。"), ("乙", "文章报告晚间等待时间较长。")):
        field("材料" + tag + "标题").fill("笔记对照" + tag + mark)
        field("材料" + tag + "正文").fill(text + mark)
    hit("放入对读区")
    for i in range(2):
        page.locator(".original-page").nth(i).locator(".column-text button").first.tap()
    field("共同出处").fill("同一份调查" + mark)
    hit("标为同源并保存")
    app.see("同源转述")
    hit("研究与写作")

    def tab(name):
        page.get_by_role("navigation", name="研究工具").get_by_role(
            "button", name=name, exact=True
        ).click()

    tab("想法")
    return tab
