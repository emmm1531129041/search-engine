import initJieba, { addDefaultDict, split } from "@isdk/nlp-jieba";
import jiebaWasmUrl from "../node_modules/@isdk/nlp-jieba/dist/web/jieba_bg.wasm?url";
import {
  createHighlightSegments,
  createPageTokens,
  normalizeKeywords,
  paginate,
} from "./search-utils.js";
import "./styles.css";

const searchForm = document.querySelector("#search-form");
const queryInput = document.querySelector("#query-input");
const searchButton = document.querySelector("#search-button");
const feedback = document.querySelector("#feedback");
const resultSection = document.querySelector("#result-section");
const resultCount = document.querySelector("#result-count");
const resultQuery = document.querySelector("#result-query");
const resultDescription = document.querySelector("#result-description");
const keywordList = document.querySelector("#keyword-list");
const pageStatus = document.querySelector("#page-status");
const resultList = document.querySelector("#result-list");
const pagination = document.querySelector("#pagination");

const state = {
  query: "",
  keywords: [],
  repositories: [],
  currentPage: 1,
  searched: false,
};

let jiebaInitialization;

document.querySelectorAll("[data-query]").forEach((button) => {
  button.addEventListener("click", () => {
    queryInput.value = button.dataset.query ?? "";
    searchForm.requestSubmit();
  });
});

/** 浏览器首次搜索时加载 WASM 和结巴默认词典，后续搜索直接复用。 */
function ensureJiebaReady() {
  if (!jiebaInitialization) {
    jiebaInitialization = (async () => {
      // 显式传入 Vite 生成的资源地址，避免依赖包通过 import.meta.url
      // 推导路径时请求到 SPA 的 index.html。
      await initJieba({ module_or_path: jiebaWasmUrl });
      await addDefaultDict();
    })().catch((error) => {
      // 不缓存失败的初始化 Promise，使临时资源错误可以在下次搜索时恢复。
      jiebaInitialization = undefined;
      throw error;
    });
  }
  return jiebaInitialization;
}

searchForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const query = queryInput.value.trim();
  if (!query) {
    showFeedback("请输入需要搜索的关键词。", "warning");
    queryInput.focus();
    return;
  }

  setLoading(true);
  clearFeedback();
  try {
    let keywords = [];
    try {
      await ensureJiebaReady();
      const words = split(query, { mode: "Search", hmm: true });
      keywords = normalizeKeywords(words);
    } catch (highlightError) {
      // 分词模块只用于前端高亮；加载失败不应阻断后端检索。
      console.warn("Jieba 高亮模块不可用，继续执行普通搜索。", highlightError);
    }

    const response = await fetch(`/api/search?query=${encodeURIComponent(query)}`, {
      headers: { Accept: "application/json" },
    });

    if (!response.ok) {
      throw new Error(`后端返回 HTTP ${response.status}`);
    }

    const payload = await response.json();
    if (!Array.isArray(payload)) {
      throw new Error("后端响应格式错误：应返回仓库数组");
    }

    state.query = query;
    state.keywords = keywords;
    state.repositories = payload.map(normalizeRepository);
    state.currentPage = 1;
    state.searched = true;
    render();
  } catch (error) {
    state.repositories = [];
    state.searched = false;
    resultSection.hidden = true;
    showFeedback(createSearchErrorMessage(error), "error");
  } finally {
    setLoading(false);
  }
});

function createSearchErrorMessage(error) {
  const message = error instanceof Error ? error.message : "未知错误";
  if (/WebAssembly|wasm|magic word/i.test(message)) {
    return `结巴分词模块加载失败：${message}。请刷新页面后重试。`;
  }
  if (/HTTP|fetch|network|Failed to fetch/i.test(message)) {
    return `后端搜索接口访问失败：${message}。请确认 Java 服务已启动。`;
  }
  return `搜索失败：${message}`;
}

function normalizeRepository(repository) {
  return {
    id: repository?.id ?? null,
    fullName: String(repository?.fullName ?? "未命名仓库"),
    htmlUrl: String(repository?.htmlUrl ?? ""),
    // 兼容老师定义的 readme 字段和当前 Java 服务的 readmeSnippet 字段。
    readme: String(repository?.readme ?? repository?.readmeSnippet ?? ""),
    repositoryId: repository?.repositoryId ?? null,
  };
}

function render() {
  if (!state.searched) {
    resultSection.hidden = true;
    return;
  }

  resultSection.hidden = false;
  resultCount.textContent = String(state.repositories.length);
  resultQuery.textContent = `“${state.query}”`;
  resultDescription.textContent = `找到 ${state.repositories.length} 个相关仓库，按综合相关度排列`;
  renderKeywords();

  const pageData = paginate(state.repositories, state.currentPage);
  state.currentPage = pageData.page;
  pageStatus.textContent = pageData.pageCount > 0
    ? `第 ${pageData.page} / ${pageData.pageCount} 页`
    : "暂无分页";

  resultList.replaceChildren();
  if (pageData.items.length === 0) {
    resultList.append(createEmptyResult());
  } else {
    pageData.items.forEach((repository, index) => {
      const sequence = (pageData.page - 1) * 10 + index + 1;
      resultList.append(createRepositoryCard(repository, sequence));
    });
  }
  renderPagination(pageData.page, pageData.pageCount);
}

function renderKeywords() {
  keywordList.replaceChildren();
  if (state.keywords.length === 0) {
    const empty = document.createElement("span");
    empty.className = "keyword-empty";
    empty.textContent = "未产生有效词项";
    keywordList.append(empty);
    return;
  }

  state.keywords.forEach((keyword) => {
    const tag = document.createElement("span");
    tag.className = "keyword-tag";
    tag.textContent = keyword;
    keywordList.append(tag);
  });
}

function createRepositoryCard(repository, sequence) {
  const article = document.createElement("article");
  article.className = "repo-card";

  const cover = document.createElement("div");
  cover.className = `repo-cover cover-${((sequence - 1) % 4) + 1}`;
  const coverGrid = document.createElement("span");
  coverGrid.className = "cover-grid";
  const coverIcon = document.createElement("span");
  coverIcon.className = "cover-icon";
  coverIcon.textContent = "</>";
  const coverName = document.createElement("span");
  coverName.className = "cover-name";
  coverName.textContent = getRepositoryInitials(repository.fullName);
  cover.append(coverGrid, coverIcon, coverName);

  const repositoryMain = document.createElement("div");
  repositoryMain.className = "repo-main";

  const title = document.createElement("div");
  title.className = "repo-title";
  const titleLink = document.createElement("a");
  titleLink.textContent = repository.fullName;
  configureExternalLink(titleLink, repository.htmlUrl);
  title.append(titleLink);

  const urlLink = document.createElement("a");
  urlLink.className = "repository-url";
  urlLink.textContent = repository.htmlUrl || "未提供仓库地址";
  configureExternalLink(urlLink, repository.htmlUrl);

  const readme = document.createElement("div");
  readme.className = "readme-content";
  if (!repository.readme) {
    readme.classList.add("readme-empty");
    readme.textContent = "该仓库暂无 README 内容";
  } else {
    appendHighlightedText(readme, repository.readme, state.keywords);
  }

  const meta = document.createElement("div");
  meta.className = "repo-meta";
  const source = document.createElement("span");
  source.innerHTML = "<i>G</i> Gitee 仓库";
  const sequenceText = document.createElement("span");
  sequenceText.textContent = `结果 #${sequence}`;
  meta.append(source, sequenceText);

  repositoryMain.append(title, urlLink, readme, meta);

  const openLink = document.createElement("a");
  openLink.className = "open-link";
  openLink.textContent = "↗";
  openLink.setAttribute("aria-label", `打开仓库 ${repository.fullName}`);
  configureExternalLink(openLink, repository.htmlUrl);

  article.append(cover, repositoryMain, openLink);
  return article;
}

function getRepositoryInitials(fullName) {
  const repositoryName = fullName.split("/").at(-1) || fullName;
  const words = repositoryName.split(/[-_.\s]+/).filter(Boolean);
  const initials = words.slice(0, 2).map((word) => word[0]).join("");
  return (initials || repositoryName.slice(0, 2)).toLocaleUpperCase("en-US");
}

function appendHighlightedText(container, text, keywords) {
  createHighlightSegments(text, keywords).forEach((segment) => {
    if (segment.highlighted) {
      const mark = document.createElement("mark");
      mark.textContent = segment.text;
      container.append(mark);
    } else {
      container.append(document.createTextNode(segment.text));
    }
  });
}

function configureExternalLink(anchor, rawUrl) {
  try {
    const url = new URL(rawUrl);
    if (url.protocol !== "http:" && url.protocol !== "https:") {
      throw new Error("unsupported protocol");
    }
    anchor.href = url.href;
    anchor.target = "_blank";
    anchor.rel = "noopener noreferrer";
  } catch {
    anchor.removeAttribute("href");
    anchor.classList.add("invalid-link");
  }
}

function createEmptyResult() {
  const empty = document.createElement("div");
  empty.className = "empty-result";
  const icon = document.createElement("span");
  icon.setAttribute("aria-hidden", "true");
  icon.textContent = "⌕";
  const title = document.createElement("strong");
  title.textContent = "没有找到匹配的仓库";
  const description = document.createElement("p");
  description.textContent = "可以尝试更换关键词或缩短搜索内容。";
  empty.append(icon, title, description);
  return empty;
}

function renderPagination(currentPage, pageCount) {
  pagination.replaceChildren();
  if (pageCount <= 1) {
    pagination.hidden = true;
    return;
  }

  pagination.hidden = false;
  pagination.append(createPageButton("上一页", currentPage - 1, currentPage === 1, false));

  createPageTokens(currentPage, pageCount).forEach((token) => {
    if (token === null) {
      const ellipsis = document.createElement("span");
      ellipsis.className = "pagination-ellipsis";
      ellipsis.textContent = "…";
      pagination.append(ellipsis);
      return;
    }
    pagination.append(createPageButton(String(token), token, false, token === currentPage));
  });

  pagination.append(
    createPageButton("下一页", currentPage + 1, currentPage === pageCount, false),
  );
}

function createPageButton(label, targetPage, disabled, active) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "page-button";
  button.textContent = label;
  button.disabled = disabled;
  if (active) {
    button.classList.add("active");
    button.setAttribute("aria-current", "page");
  }
  button.addEventListener("click", () => {
    state.currentPage = targetPage;
    render();
    resultSection.scrollIntoView({ behavior: "smooth", block: "start" });
  });
  return button;
}

function setLoading(loading) {
  searchButton.disabled = loading;
  queryInput.disabled = loading;
  searchButton.classList.toggle("loading", loading);
  searchButton.setAttribute("aria-busy", String(loading));
}

function showFeedback(message, type) {
  feedback.textContent = message;
  feedback.className = `feedback ${type}`;
  feedback.hidden = false;
}

function clearFeedback() {
  feedback.textContent = "";
  feedback.className = "feedback";
  feedback.hidden = true;
}
