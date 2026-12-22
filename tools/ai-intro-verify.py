"""课堂演算复核。只使用自编样本，不读取个人学习记录或调用模型。"""
import json
from itertools import product
from math import isclose
from pathlib import Path

# This fixed function is also shown to students in 4.2. Do not execute text from JSON.
def counts(rows, t):
    out = [0, 0, 0, 0]
    for score, y in rows:
        i = (0 if score >= t else 2) + (1 - y)
        out[i] += 1
    return out


def reference(rows, threshold):
    """Independent count by logical condition, in TP, FP, FN, TN order."""
    result = []
    for predict, actual in [(True, 1), (True, 0), (False, 1), (False, 0)]:
        result.append(sum((s >= threshold) == predict and y == actual for s, y in rows))
    return result


def verify():
    path = Path(__file__).resolve().parents[1] / 'curriculum' / 'ai-intro.json'
    course = json.loads(path.read_text(encoding='utf-8'))
    sections = {s['id']: s for c in course['chapters'] for s in c['lessons']}
    expected_code = "rows = [(0.8, 1), (0.6, 0), (0.45, 1), (0.3, 0)]\ndef counts(rows, t):\n    out = [0, 0, 0, 0]\n    for score, y in rows:\n        i = (0 if score >= t else 2) + (1 - y)\n        out[i] += 1\n    return out\nprint(counts(rows, 0.5))"
    assert sections['4.2']['example'].startswith(expected_code + '\n')
    domain = list(product((0.49, 0.5, 0.51), (0, 1)))
    trials = 0
    for length in range(5):
        for rows in product(domain, repeat=length):
            answer = counts(rows, 0.5)
            assert answer == reference(rows, 0.5)
            assert sum(answer) == length
            trials += 1
    validation = [(0.9, 1), (0.8, 0), (0.7, 1), (0.6, 1), (0.4, 0), (0.2, 0)]
    cells = [counts(validation, t) for t in (0.5, 0.7, 0.9)]
    assert [fp + 2 * fn for _, fp, fn, _ in cells] == [1, 3, 4]
    assert [4 * fp + fn for _, fp, fn, _ in cells] == [4, 5, 2]
    assert counts([(0.8, 1), (0.6, 0), (0.45, 1), (0.3, 0)], 0.5) == [1, 1, 1, 1]

    # Module 4 uses an independent table and a separate holdout.
    alternate = [(0.85, 1), (0.75, 0), (0.65, 1), (0.55, 0), (0.35, 1)]
    holdout = [(0.6, 1), (0.59, 0), (0.72, 0), (0.91, 1)]
    assert [counts(alternate, t) for t in (0.6, 0.8)] == [[2, 1, 1, 1], [1, 0, 2, 2]]
    assert counts(holdout, 0.6) == [2, 1, 0, 1]
    assert '[2,1,0,1]' in course['exams'][3]['tasks'][1]['explain']

    # Verify the gradient by symmetric differences, independently of the formula.
    def loss(w):
        return 0.5 * (2 * max(w, 0) - 4) ** 2

    h = 1e-6
    deriv = (loss(3 + h) - loss(3 - h)) / (2 * h)
    assert isclose(deriv, 4, abs_tol=1e-7)
    assert isclose(loss(3 - 0.1 * deriv), 0.72, abs_tol=1e-7)
    assert '0.72' in sections['2.6']['transfer']['explain']
    print(f'{trials} 组离线计数对照、阈值与独立留出样本、梯度差分通过。')


if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('请使用默认模式执行复核，不要关闭断言。')
    verify()
