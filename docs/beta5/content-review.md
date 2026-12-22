# 五门课的题面和评分复核

抽选 28 题，其中经济学 12 题、管理学 4 题、大学语文 2 题、学术写作 6 题、大学英语 4 题。修改 14 个题干、14 条解析、5 组自评要点和 11 道题的 22 个干扰项及反馈。部分题目同时改了多项。题号、分值、正确选项原文和位置保留，五门课均已换版。

## 换一个条件重算

- [经济学](../../curriculum/economics.json)期中 A 第 4 题现在明确要求列五个班次方案的总净值。每人日薪 42 时，0 至 4 人的净值依次为 0、−2、16、19、−3，选 3 人。只把日薪改成 46，选 2 人。
- 期中 B 第 5 题先问统一价格，再指定配对。枚举一对一交易得最高总剩余 70，可用统一价 65 至 75。指定配对后，第一位卖家至少要 90，第二位买家最多给 75。允许分别议价才能让两对都自愿成交，总剩余 20，损失 50。若只把第一位卖家的成本降到 75，统一价 75 也可行。
- [管理学](../../curriculum/management.json)、[大学语文](../../curriculum/chinese.json)和写作的错误选项改为同一情境下可能出现的误判。例如，老顾客再次送修可能换了设备，不能直接当成同一故障复发。11 道修订选择题均复查了三项反馈和选项长度，长度检查只用于发现编题线索。
- [英语](../../curriculum/english.json) 1.1 改查名额和逐位读数，3.1 把字幕人数的英文回答收为一句。4.2 允许合理的缩写、倒装和表示可能的过去反事实表达。参见 [British Council 倒装条件句](https://learnenglish.britishcouncil.org/free-resources/grammar/c1/inversion-conditionals)和[剑桥条件句用法](https://dictionary.cambridge.org/grammar/british-grammar/third-conditional)。
- [学术写作](../../curriculum/writing.json) 4.3 明确核对在线首发、卷期及查不到 DOI 的处理。原课所列 GB/T 7714—2025 自 2026 年 7 月 1 日实施并替代 2015 版，已对照[全国标准信息公共服务平台](https://std.samr.gov.cn/gb/search/gbDetailedCNF?id=4507EFE13D37CB6AE06397BE0A0A601F)和[国家标准全文公开系统](https://openstd.samr.gov.cn/bzgk/std/newGbInfo?hcno=C6CE52E55AC09B9C79A20AEA77CEDD14)。具体格式仍需看本班要求。

## 如何复验

在仓库根目录用 Node.js 24 运行。前两项无需安装包。第三项在 `web` 目录安装依赖后回到根目录执行。

```sh
node tools/content-review.mjs
node tools/retrieval-course-audit.mjs
node --experimental-strip-types tools/content-review.mjs --workbook
```

三项均通过。第一项另在只有脚本和五个 JSON 文件的目录中跑通。第二项的 [12 门课统计](retrieval-course-audit.md)另列。第三项调用网页交卷逻辑，逐一检查 11 道选择题的每个选项、17 道开放题的自评、空答和跨版草稿。另用改动前的课程副本模拟交卷，保存并重读后 28 题的旧答卷仍保持原文。这一步依赖先前副本，未纳入通用脚本。

以上采用自编材料和模拟作答，未在本轮重跑安卓。尚未由教师逐题审定，也没有真实班级的答题分布。
