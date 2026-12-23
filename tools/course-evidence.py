"""Build the offline index for reviewers without fetching student or publisher data."""
from collections import Counter, defaultdict
from pathlib import Path
from statistics import median
import argparse
import json
import re
import unicodedata

BASE = Path(__file__).resolve().parents[1]
DATA = BASE / 'curriculum'
DOCS = BASE / 'docs/beta5'
WEB = 'https://xkr66607.github.io/OneRow-SQL/#/semester/'

# Manually transcribed reference counts. Do not infer a syllabus from the
# number of lessons currently authored. Secondary books have no such claim.
# Public unit, number of units, authored groups, authored lessons, qualifier.
OUTLINE = {
    'accounting': ('讲', 27, 3, 27, '东北大学 3 单元，东北财大教材仅选题'),
    'ai-intro': ('单元', 4, 4, 23, '北工大 0010923，实验与设计分路线'),
    'calculus': ('节', 82, 12, 82, '同济八版上 46、下 36，附录及习题栏另计'),
    'chemistry': ('编号主题', 123, 10, 123, '天津大学 2026 秋，10 章'),
    'chinese': ('必讲单元', 12, 12, 17, '河南师大必讲篇目，另选与电影课未收'),
    'computing': ('编排组', 10, 10, 25, '九讲及数据库专题重组，3 项 WPS 实验另组一章'),
    'discrete': ('节', 47, 14, 47, '屈婉玲等，2011 年版'),
    'drawing': ('单元', 7, 7, 28, '课程 1449992184，重复示范合讲'),
    'economics': ('节', 49, 12, 49, '华中农业大学 12 章，微观与宏观合计'),
    'electronics': ('章', 10, 10, 29, '课程 1207182804'),
    'english': ('环节', 9, 9, 23, '杉达大学英语综合英语第一学期，A 班 7/7，B 班 6/6，另含导论和复习'),
    'enterprise': ('节', 28, 10, 28, '河南理工大学 10 章'),
    'ethics': ('节及绪论', 20, 7, 20, '2023 年版，6 章 19 节与绪论'),
    'history': ('节及导言', 37, 11, 37, '2023 年版，10 章 36 节与导言'),
    'linear-algebra': ('节', 30, 6, 30, '同济七版，含第 6 章'),
    'logic': ('知识点', 45, 10, 45, '西北大学 10 章'),
    'management': ('单元', 11, 11, 42, '暨南大学第 17 次开课'),
    'marxism': ('节及导论', 22, 8, 22, '2023 年版，7 章 21 节与导论'),
    'mental-health': ('知识点', 21, 7, 21, '福州大学 7 周'),
    'os': ('单元', 7, 7, 25, '上海建桥学院 2050439'),
    'physics': ('节', 122, 15, 122, '普通物理学八版，共 15 章，上下册合一'),
    'physics-lab': ('单元', 11, 11, 23, '课程 1452071234，预习和处理数据'),
    'policy': ('专题', 6, 6, 12, '2026 年秋一校问题清单，其他学期另核'),
    'probability': ('节', 65, 15, 65, '浙大五版，含第 10 章及后续'),
    'programming': ('单元', 11, 11, 25, '上海建桥学院 2050419，C 语言'),
    'retrieval': ('节', 14, 5, 14, '青海大学 2023 版，16 学时'),
    'statistics': ('节', 38, 9, 38, '袁卫等第五版'),
    'structures': ('讲', 12, 12, 32, '浙大课程 93001，原序重组'),
    'theory': ('节及首尾', 24, 10, 24, '2023 年版，8 章 22 节与导论、结束语'),
    'writing': ('模块', 15, 5, 15, '长江师范学院，3 个模块一组'),
}
BOOKS = set('calculus discrete ethics history linear-algebra marxism physics probability statistics theory'.split())


def load(name):
    return json.loads((DATA / (name + '.json')).read_text(encoding='utf-8'))


def ensure(ok, *context):
    if not ok:
        raise ValueError(str(context))


def cell(s):
    return str(s).replace('|', r'\|').replace('\n', ' ').replace('<', '&lt;').replace('>', '&gt;')


def make():
    access = load('review/access')
    directory = load('directory')
    ensure(len(directory) == len(OUTLINE) and set(OUTLINE) == {c['id'] for c in directory}, 'directory')
    counts = Counter()
    statuses = Counter(access['links'].values())
    urls, prompts, numbers = set(), set(), set()
    pages = {}
    summary, sources = [], []
    detail, lengths = [], []
    for entry in sorted(directory, key=lambda c: (c['group'], c['title'])):
        key = entry['id']
        c = load(key)
        title = c['title']
        tag = '教材' if key in BOOKS else '课程'
        ensure(title == entry['title'] and (DOCS / (key + '.md')).is_file(), key)
        source = {s['id']: s for s in c['sources']}
        books = {b['id']: b for b in c['books']}
        lines = (DATA / (key + '.json')).read_text(encoding='utf-8').splitlines()
        line_ids = {}
        for n, line in enumerate(lines, 1):
            m = re.fullmatch(r'\s*"id":\s*"([^"]+)",?', line)
            if m:
                line_ids[m[1]] = n
        lessons = {l['id']: l for ch in c['chapters'] for l in ch['lessons']}
        unit, length, groups, size, qualifier = OUTLINE[key]
        ensure(len(lessons) == size and len(c['chapters']) == groups, key, 'outline changed')
        ensure(length in (size, groups), key, 'unmapped outline unit')
        ensure(len(c['exams']) >= 2, key, 'forms')
        names = ' '.join(f['title'] for f in c['exams'])
        if key not in ('physics-lab', 'ai-intro', 'drawing'):
            ensure('期中' in names and '期末' in names, key, 'missing exams')
        tasks = defaultdict(list)
        forms = defaultdict(list)
        local = Counter()

        def add(item, anchor, form=''):
            lesson = item.get('lesson', anchor)
            ensure(lesson in lessons, key, lesson)
            ensure(item['question'].strip() and item['explain'].strip(), key, lesson)
            q = ''.join(unicodedata.normalize('NFKC', item['question']).split())
            normalized = re.sub(r'\d+', '#', q)
            ensure(q not in prompts and normalized not in numbers, key, lesson, 'repeated prompt')
            numbers.add(normalized)
            prompts.add(q)
            choice = 'options' in item
            if choice:
                ensure(0 <= item['correct'] < len(item['options']) == len(item['feedback']), key, lesson)
            else:
                ensure(any(t.strip() for t in item['rubric']), key, lesson)
            local['choice' if choice else 'open'] += 1
            local['exam' if form else 'practice'] += 1
            (forms if form else tasks)[lesson].append(form or ('选' if choice else '评'))

        for ch in c['chapters']:
            for l in ch['lessons']:
                lid = l['id']
                ensure(all(l[field].strip() for field in ('concept', 'conditions', 'example', 'question', 'trap')), key, lid)
                for t in l.get('steps', []) + [l['training'], l['transfer']] + l.get('tasks', []):
                    add(t, lid)
                local['elective'] += int(l['elective'])
                local['partial'] += int(bool(l.get('electivePart')))
            add(ch['challenge'], ch['lessons'][-1]['id'])
            for t in ch.get('tasks', []):
                add(t, ch['lessons'][0]['id'])
        exam_rows = []
        for j, exam in enumerate(c['exams'], 1):
            total = sum(t.get('points', 1) for t in exam['tasks'])
            closed = sum('options' in t for t in exam['tasks'])
            for i, t in enumerate(exam['tasks'], 1):
                add(t, None, f'{j}.{i}')
            exam_rows.append(f"| {j} | {cell(exam['title'])} | {exam['minutes']} | {closed} / {len(exam['tasks']) - closed} | {total} | {cell(exam['review'])} |")
        local.update(groups=groups, lessons=size, papers=len(c['exams']), targets=len(forms))
        # Count the four teaching paragraphs in the same units as the browser.
        sizes = [
            sum(len(l[f].encode('utf-16-le')) // 2 for f in ('concept', 'conditions', 'example', 'trap'))
            for l in lessons.values()
        ]
        lengths.extend(sizes)
        local['guided'] = sum(bool(l.get('steps')) for l in lessons.values())
        local['short'] = sum(n < 300 for n in sizes)
        counts.update(local)
        lesson_rows, book_rows, source_rows = [], [], []
        for ch in c['chapters']:
            book = books[ch['book']]
            for l in ch['lessons']:
                lid = l['id']
                ensure(lid in line_ids and len(tasks[lid]) >= 2, key, lid)
                ids = l.get('sources') or [book['source']]
                ensure(all(i in source for i in ids), key, lid, 'source')
                basis = '、'.join(ids) + ('' if l.get('sources') else '（章）')
                variant = '选学' if l['elective'] else '常规'
                if l.get('electivePart'):
                    variant += '，选读' + l['electivePart']
                src = f'../../../curriculum/{key}.json#L{line_ids[lid]}'
                reg = f'{tasks[lid].count("选")} / {tasks[lid].count("评")}'
                references = '、'.join(forms[lid]) or '未单列'
                lesson_rows.append(f"| [{lid} {cell(l['title'])}]({WEB}{key}~{lid}) | {cell(variant)} | {basis} | [{cell(l['question'])}]({src}) | {reg} | {references} |")
        for b in c['books']:
            used = any(ch['book'] == b['id'] for ch in c['chapters'])
            where = tag + '主线' if used else '补充参阅'
            isbn = b.get('isbn') or '未列'
            book_rows.append(f"| {where} | {b['source']} | {cell(b['title'])} | {cell(b['authors'])} | {cell(b['publisher'])} | {cell(b['edition'])} | {isbn} |")
        for s in c['sources']:
            url = s['url']
            urls.add(url)
            label = access['labels'][access['links'][url]]
            ref = f"[{cell(s['title'])}](<{url}>)"
            source_rows.append(f"| {s['id']} | {ref} | {s['checked']} | {label} | {cell(s['proof'])} | {cell(s['rights'])} |")
        sources.append(f"## [{title}](lessons/{key}.md)\n\n" + source_head + '\n' + '\n'.join(source_rows))
        cov = f'{length}/{length} {unit}'
        anchor = f"[{title}](lessons/{key}.md)"
        detail.append(
            f"| {anchor} | {size} | {median(sizes):g} | {local['short']} | {local['guided']} | "
            f"{local['choice']} | {local['open']} | {size - local['targets']} |"
        )
        summary.append(f"| {c['group']} | {anchor} | {tag} {cov} | {qualifier} | {size}（{local['elective']}） | {local['practice']} | {local['papers']} / {local['exam']} | {local['targets']}/{size} |")
        page = [
            f'# {title} · 逐节对照',
            f"[开始学习]({WEB}{key}) · [课程清单](../curriculum.md) · [范围与复算记录](../{key}.md) · [全部原始字段](../../../curriculum/{key}.json)",
            f"{c['version']} · {tag} {cov}。{qualifier}。共 {groups} 组、{size} 节、{local['practice']} 项课内任务。{local['targets']} 节有考核直接定位，另 {size - local['targets']} 节可练但未单列考核。本人教学班待导入通知或大纲后另核。",
            c['scope'], '## 从一节课反查',
            '点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。',
            '| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |\n| --- | --- | --- | --- | ---: | --- |\n' + '\n'.join(lesson_rows),
            '## 独立考核', '每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。',
            '| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |\n| ---: | --- | ---: | ---: | ---: | --- |\n' + '\n'.join(exam_rows),
            '## 书目、版本与取用范围',
            '| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |\n| --- | --- | --- | --- | --- | --- | --- |\n' + '\n'.join(book_rows),
            '## 来源', source_head + '\n' + '\n'.join(source_rows),
        ]
        pages[f'lessons/{key}.md'] = '\n\n'.join(page)
    ensure(urls == set(access['links']), 'unknown or stale URLs')
    report = '、'.join(f"{n} 项{access['labels'][s]}" for s, n in statuses.most_common())
    pages['sources.md'] = '\n\n'.join([
        '# 教材、课程与参考来源', '[逐课清单](curriculum.md) · [链接检查快照](../../curriculum/review/access.json)',
        f"核对日按各条记录。{access['date']} 的可访问性快照含 {len(urls)} 个不同地址。{report}。",
        '收到标题或文件头只能说明链路响应。内容核对的范围看各条依据。书目和学校选用分开记录，不能从出版信息推断班级采用。第三方页面可能需要登录、付费或校内访问。本包不含这些页面或书籍的全文。', *sources])
    pages['curriculum.md'] = '\n\n'.join([
        '# 公共课核对清单 · Beta 5.1',
        f"按所列一门公开课或选定教材的教学主线，收录 {len(summary)} 门，{counts['groups']} 个章节组，{counts['lessons']} 节。其中 {counts['elective']} 节整节选学，{counts['partial']} 节另标选读内容。每节都能直接打开，含讲解、适用条件、演示、易错处、随堂任务与换情境练习。",
        f"可从第一节学到结课并交卷的自编课共 {len(summary)} 门。仅计 {len(BOOKS)} 门按指定教材主目录、{len(summary)-len(BOOKS)} 门按指定公开课或大纲编排的独立课程。在所列主线单位内无整组缺失。其他教材只覆盖部分主题，未列入整本覆盖。复习包、短课、上下册、教学班、别名、参考书和外链增计 0 门。一个学生本班实际采用的书、进度、删节和考试范围需要本班通知，分母未知。教师逐节审定和真实学习效果待核。",
        '大学英语按上海杉达学院公开大纲第一学期 A 班七个单元编排，B 班跳过第六单元。期末整卷按 A 班抽查。经济学两本分册另核对教材采选系统书目。大学语文仅覆盖指定必讲篇目。实作课包含自编设计和数据任务，线下操作仍需相应设备。形势与政策限列出的学校和学期。',
        f"课内 {counts['practice']} 项，另有 {counts['papers']} 份模拟卷或作品考核、{counts['exam']} 项。合计 {len(prompts)} 项，其中 {counts['choice']} 项客观选择、{counts['open']} 项开放自评。{counts['targets']} 节可直接反查卷题，其余 {counts['lessons']-counts['targets']} 节的课内任务单列。卷题只按主要知识点记一次。",
        '## 从课程到一节课',
        '点击课程名看逐节明细和书目。节号通向学习页面，核心问题通向讲解、例题和解析源码。教材列按指定版次主目录核对，大纲列按公开教学单元核对，重组后的自编节数另列。与教材一一对应的章节不含索引、配套资源及附录。各学科记录给出压缩、合讲和未选范围。',
        '| 组别 | 课名 | 主线覆盖 | 分母与边界 | 自编节（选） | 练习 | 卷 / 题 | 直接考核节 |\n| --- | --- | --- | --- | ---: | ---: | ---: | ---: |\n' + '\n'.join(summary),
        '## 分步练习、开放自评与考核范围',
        '按一节课的讲解、条件、例子和易错处合计长度统计，单位为 UTF-16 代码单元。'
        '长度只帮助定位需要抽读的章节。分步节仅统计单列推演任务的节数。客观与自评合计含课内和卷面。'
        '未直接考核指没有卷题以这一节为主节号，仍可能包含在综合题中。',
        f"全库中位数 {median(lengths):g}，范围 {min(lengths)} 至 {max(lengths)}。"
        f"{counts['short']} 节不足 300，其中 {sum(n < 200 for n in lengths)} 节不足 200。"
        f"{counts['guided']} 节有分步推演。[本次题目修订和旧卷复查](review-6.md)",
        '| 课程 | 节 | 四段中位数 | 低于 300 | 分步节 | 客观题 | 开放自评 | 未直接考核节 |\n'
        '| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n' + '\n'.join(detail),
        '## 如何复查',
        '1. 抽高数的连续性、微积分基本公式、幂级数和任一非首章节。在[逐节表](lessons/calculus.md)按标题定位，先独立作答，再查看适用条件、易错点和解析。上下册合计一门。\n2. [来源清单](sources.md)区分目录和正文核对。章依据仅说明该节所在范围，不能推断出版社逐句背书。对任一真实班级先核学期、大纲、班名和通知。缺这些资料时不计算本班覆盖率。\n3. 用 `node tools/check-curriculum.mjs` 检查结构，用 `python tools/course-evidence.py --check` 重算本表、行号和题目归属，再用 `node --experimental-strip-types --test web/tests/bank.test.mjs` 检查保存、乱序、重开、判分和重复交卷。分科复算范围在各课记录内。',
        '题面按 Unicode 规范化、去空白、数字串替换逐项核对，未发现完全重复或仅换数字的题面。同知识点练习视为变式，语义近似与改写尚未逐题人工判定。试卷使用独立题面，不能凭题面不同就声称每道均为学生从未见过的综合题。没有收录校方真题。评分点供对照，空答、自评、借助帮助和独立完成分开。',
    ])
    return {p: s.rstrip() + '\n' for p, s in pages.items()}


source_head = '| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |\n| --- | --- | --- | --- | --- | --- |'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='read only')
    args = parser.parse_args()
    pages = make()
    for name, content in pages.items():
        p = DOCS / name
        ensure(p.resolve() == p and p.is_relative_to(BASE), p)
        if args.check:
            ensure(p.read_text(encoding='utf-8') == content, name, 'index out of date')
        else:
            p.parent.mkdir(exist_ok=True)
            p.write_text(content, encoding='utf-8', newline='\n')
    print(f'{len(pages) - 2} course maps and two indexes verified.')


if __name__ == '__main__':
    main()
