"use strict";

const form = document.querySelector("#filters");
const rows = document.querySelector("#rows");
const status = document.querySelector("#status");
const summary = document.querySelector("#summary");
const size = document.querySelector("#size");
const previous = document.querySelector("#prev");
const next = document.querySelector("#next");
const states = ["", "编辑", "待审核", "已撤审", "审核通过", "进行中", "审核拒绝", "已关闭", "已开启"];
const dateFormat = new Intl.DateTimeFormat("zh-CN", {dateStyle: "medium", timeStyle: "short"});
let page = 1;
let filters = {};
let activeRequest;

function text(parent, tag, value, className) {
  const element = document.createElement(tag);
  element.textContent = value == null ? "—" : value;
  if (className) {
    element.className = className;
  }
  parent.append(element);
  return element;
}

function formatDate(value) {
  const date = new Date(value);
  return value == null || Number.isNaN(date.getTime()) ? "—" : dateFormat.format(date);
}

function showRows(activities) {
  const fragment = document.createDocumentFragment();
  for (const activity of activities) {
    const row = document.createElement("tr");
    const name = text(row, "td", activity.activityName);
    text(name, "span", activity.activityId, "muted");
    const stateCell = row.insertCell();
    text(stateCell, "span", states[activity.state] || "未知", activity.state === 5 ? "state running" : "state");
    text(row, "td", (activity.stockSurplusCount ?? "—") + " / " + (activity.stockCount ?? "—"));
    const dates = text(row, "td", formatDate(activity.beginDateTime));
    text(dates, "span", "至 " + formatDate(activity.endDateTime), "muted");
    text(row, "td", activity.creator);
    fragment.append(row);
  }
  rows.replaceChildren(fragment);
}

function showStatus(message, isError = false) {
  status.hidden = !message;
  status.textContent = message;
  status.classList.toggle("error", isError);
}

async function loadActivities() {
  if (activeRequest) {
    activeRequest.abort();
  }
  const request = new AbortController();
  activeRequest = request;
  previous.disabled = true;
  next.disabled = true;
  summary.textContent = "";
  rows.replaceChildren();
  showStatus("正在加载活动…");
  const params = new URLSearchParams({...filters, page, size: size.value});

  try {
    const response = await fetch("api/activities?" + params, {signal: request.signal});
    if (!response.ok) {
      const message = response.status === 401 ? "登录已失效，请重新加载页面。"
        : response.status === 400 ? "筛选条件无效，请检查后重新查询。"
        : "活动列表加载失败，请重试。";
      throw new Error(message);
    }
    const result = await response.json();
    if (activeRequest !== request) {
      return;
    }
    const pages = Math.max(1, Math.ceil(result.total / Number(size.value)));
    if (page > pages) {
      page = pages;
      return loadActivities();
    }
    showRows(result.rows);
    showStatus(result.rows.length === 0 ? "没有符合条件的活动。" : "");
    summary.textContent = "共 " + result.total + " 条 · 第 " + page + " / " + pages + " 页";
    previous.disabled = page === 1;
    next.disabled = page >= pages;
  } catch (error) {
    if (activeRequest === request && error.name !== "AbortError") {
      showStatus(error instanceof TypeError ? "连接失败，请重试。" : error.message, true);
    }
  }
}

form.addEventListener("submit", event => {
  event.preventDefault();
  filters = Object.fromEntries([...new FormData(form)]
    .map(([key, value]) => [key, value.trim()])
    .filter(([, value]) => value.length > 0));
  page = 1;
  loadActivities();
});

form.addEventListener("reset", () => {
  filters = {};
  page = 1;
  loadActivities();
});

size.addEventListener("change", () => {
  page = 1;
  loadActivities();
});
previous.addEventListener("click", () => {
  page -= 1;
  loadActivities();
});
next.addEventListener("click", () => {
  page += 1;
  loadActivities();
});

loadActivities();
