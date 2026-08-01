/** 每页固定展示的仓库数量。 */
export const PAGE_SIZE = 10;

/**
 * 对结巴分词结果去空、去重，并把长词放在前面，避免短词抢先匹配。
 *
 * @param {string[]} words 原始分词结果
 * @returns {string[]} 可用于高亮的关键词
 */
export function normalizeKeywords(words) {
  const uniqueWords = new Map();

  for (const value of words ?? []) {
    const word = String(value ?? "").trim();
    if (!word || !/[\p{L}\p{N}]/u.test(word)) {
      continue;
    }

    const normalizedWord = word.toLocaleLowerCase("zh-CN");
    if (!uniqueWords.has(normalizedWord)) {
      uniqueWords.set(normalizedWord, word);
    }
  }

  return [...uniqueWords.values()].sort(
    (left, right) => right.length - left.length,
  );
}

/**
 * 返回指定页的数据以及总页数。
 *
 * @template T
 * @param {T[]} items 全部搜索结果
 * @param {number} requestedPage 请求页码，从 1 开始
 * @param {number} pageSize 每页数量
 */
export function paginate(items, requestedPage, pageSize = PAGE_SIZE) {
  const safeItems = Array.isArray(items) ? items : [];
  const pageCount = Math.ceil(safeItems.length / pageSize);
  const page = pageCount === 0
    ? 1
    : Math.min(Math.max(Number(requestedPage) || 1, 1), pageCount);
  const start = (page - 1) * pageSize;

  return {
    page,
    pageCount,
    items: safeItems.slice(start, start + pageSize),
  };
}

/**
 * 将 README 拆成普通文本片段和高亮片段。
 * 返回结构化片段而不是 HTML 字符串，防止 README 内容形成 XSS。
 *
 * @param {string} text README 文本
 * @param {string[]} keywords 高亮关键词
 */
export function createHighlightSegments(text, keywords) {
  const source = String(text ?? "");
  const safeKeywords = normalizeKeywords(keywords);
  if (!source || safeKeywords.length === 0) {
    return [{ text: source, highlighted: false }];
  }

  const alternatives = safeKeywords.map(escapeRegularExpression).join("|");
  const matcher = new RegExp(`(${alternatives})`, "giu");
  const normalizedKeywords = new Set(
    safeKeywords.map((word) => word.toLocaleLowerCase("zh-CN")),
  );

  return source
    .split(matcher)
    .filter(Boolean)
    .map((part) => ({
      text: part,
      highlighted: normalizedKeywords.has(part.toLocaleLowerCase("zh-CN")),
    }));
}

/**
 * 生成紧凑的页码列表，大量结果时以 null 表示省略号。
 *
 * @param {number} currentPage 当前页
 * @param {number} pageCount 总页数
 * @returns {(number|null)[]}
 */
export function createPageTokens(currentPage, pageCount) {
  if (pageCount <= 7) {
    return Array.from({ length: pageCount }, (_, index) => index + 1);
  }

  const visiblePages = new Set([
    1,
    pageCount,
    currentPage - 1,
    currentPage,
    currentPage + 1,
  ]);
  const pages = [...visiblePages]
    .filter((page) => page >= 1 && page <= pageCount)
    .sort((left, right) => left - right);
  const tokens = [];

  pages.forEach((page, index) => {
    if (index > 0 && page - pages[index - 1] > 1) {
      tokens.push(null);
    }
    tokens.push(page);
  });
  return tokens;
}

function escapeRegularExpression(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}
