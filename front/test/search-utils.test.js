import assert from "node:assert/strict";
import test from "node:test";

import {
  createHighlightSegments,
  createPageTokens,
  normalizeKeywords,
  paginate,
} from "../src/search-utils.js";

test("51 条结果应分成 6 页，最后一页只有 1 条", () => {
  const repositories = Array.from({ length: 51 }, (_, index) => ({ id: index + 1 }));
  const firstPage = paginate(repositories, 1);
  const lastPage = paginate(repositories, 6);

  assert.equal(firstPage.pageCount, 6);
  assert.equal(firstPage.items.length, 10);
  assert.equal(lastPage.items.length, 1);
  assert.equal(lastPage.items[0].id, 51);
});

test("分词结果应去重并优先使用长词", () => {
  assert.deepEqual(
    normalizeKeywords(["数据", "结构", "数据结构", "数据", " "]),
    ["数据结构", "数据", "结构"],
  );
});

test("README 中的结巴词项应形成高亮片段", () => {
  const segments = createHighlightSegments(
    "这是数据结构与 C++ 的仓库",
    ["数据结构", "数据", "C++"],
  );
  const highlightedWords = segments
    .filter((segment) => segment.highlighted)
    .map((segment) => segment.text);

  assert.deepEqual(highlightedWords, ["数据结构", "C++"]);
});

test("大量分页时页码应包含首尾页和省略号", () => {
  assert.deepEqual(createPageTokens(50, 100), [1, null, 49, 50, 51, null, 100]);
});
