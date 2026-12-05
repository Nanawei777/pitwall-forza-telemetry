"use strict";

const $ = id => document.getElementById(id);
const pages = ["live", "history", "review", "tracks", "settings"];
const modules = { shift: "换挡灯", drive: "车辆仪表", tires: "轮胎", forces: "G 力",
  pedals: "踏板", timing: "实时圈速", map: "实时赛道地图" };
const wheelNames = ["左前", "右前", "左后", "右后"];
const chartSpecs = [
  ["车速", "km/h", [[5, "车速", "accent"]]],
  ["油门与刹车", "%", [[8, "油门", "gas"], [9, "刹车", "brake"]], [0, 100]],
  ["转速", "rpm", [[6, "转速", "accent"]]],
  ["挡位", "", [[7, "挡位", "accent"]]],
  ["转向", "%", [[10, "转向", "accent"]], [-100, 100]],
  ["G 力", "G", [[11, "横向", "gas"], [12, "纵向", "brake"], [13, "总 G", "accent"]]],
  ["轮胎温度", "°C", wheels(14)],
  ["胎面剩余", "%", wheels(18), [0, 100]],
  ["轮胎滑移", "", wheels(22)]
];
const read = (key, fallback) => {
  try { return JSON.parse(localStorage.getItem("pitwall." + key)) ?? fallback; }
  catch { return fallback; }
};
const save = (key, value) => {
  try { localStorage.setItem("pitwall." + key, JSON.stringify(value)); return true; }
  catch { return false; }
};
const pref = { theme: read("theme", "night"), borderless: read("borderless", false),
  slip: read("slip", true), modules: read("modules", {}) };
const liveMap = new MapViewConfig("live-map");
const lapMap = new MapViewConfig("lap-map");
const galleryMap = new MapViewConfig("gallery-map");
const charts = [];
const trackCache = new Map();
const selected = new Set();
let page = "live", clean = false, demo = false, live = {}, laps = [], review = null;
let restorePanel, selectedCar, revision, photoKey, lastSeen = 0, noticeTimer, reviewRequest = 0;
let cursor = 0, playing = false, follow = false, animation = 0, previousTick = 0, referenceMode = false;
let colors;
const resize = new ResizeObserver(() => drawVisible());

function wheels(index) {
  return wheelNames.map((name, i) => [index + i, name, ["accent", "gas", "brake", "compare"][i]]);
}

function initialize() {
  for (let i = 0; i < 12; i++) $("shift").append(document.createElement("i"));
  wheelNames.forEach((name, i) => {
    const item = document.createElement("div");
    item.className = "wheel";
    item.id = "wheel" + i;
    item.style.gridArea = Math.floor(i / 2) + 1 + " / " + (i % 2 ? 3 : 1);
    item.innerHTML = '<small></small><b>—</b><progress max="1" value="0"></progress><small>—</small>';
    item.firstChild.textContent = name;
    item.querySelector("progress").setAttribute("aria-label", name + "胎面剩余");
    $("tires-grid").append(item);
  });
  document.querySelectorAll("[data-module].panel").forEach(panel => {
    const button = expandButton(panel.id);
    panel.prepend(button);
  });
  document.addEventListener("click", event => {
    const button = event.target.closest("button");
    if (button?.dataset.page) showPage(button.dataset.page);
    if (button?.dataset.expand) expand(button.dataset.expand);
  });
  $("collapse").onclick = closeExpanded;
  $("clean").onclick = () => setClean(true);
  $("restore").onclick = () => setClean(false);
  $("refresh").onclick = refreshLaps;
  $("track-filter").onchange = renderLaps;
  $("car-filter").onchange = renderLaps;
  $("best-filter").onchange = renderLaps;
  $("select-shown").onclick = () => {
    const shown = filteredLaps();
    const deselect = shown.length > 0 && shown.every(row => selected.has(row.id));
    shown.forEach(row => deselect ? selected.delete(row.id) : selected.add(row.id));
    renderLaps();
  };
  $("delete-laps").onclick = () => {
    if (selected.size && confirm("删除已选中的 " + selected.size + " 圈？")) {
      manage("delete:" + [...selected].join(","), refreshLaps);
    }
  };
  $("keep-best").onclick = () => {
    if (confirm("每条赛道与每辆车的组合仅保留最快一圈。删除其余记录？")) manage("best", refreshLaps);
  };
  $("compare").onchange = () => openLap(review.lap.id, Number($("compare").value), true);
  $("reference").onclick = () => {
    referenceMode = !referenceMode;
    pause();
    configureLapMap();
    updatePlayback();
  };
  $("play").onclick = play;
  $("seek").oninput = () => {
    pause();
    follow = true;
    cursor = Number($("seek").value) * duration() / 1000;
    updatePlayback();
  };
  $("reset-map").onclick = () => { follow = false; resetMap(lapMap); };
  $("reset-gallery").onclick = () => resetMap(galleryMap);
  $("track-picker").onchange = loadGallery;
  configureSettings();
  for (const map of [lapMap, galleryMap]) mapGestures(map);
  for (const id of ["g-plot", "live-map", "lap-map", "gallery-map"]) resize.observe($(id));
  showPage("live");
  poll();
}

function expandButton(id) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "expand";
  button.dataset.expand = id;
  button.textContent = "⛶";
  button.setAttribute("aria-label", "全屏展开");
  return button;
}

function showPage(next) {
  closeExpanded();
  if (next !== "live") slip(false);
  if (page === "review" && next !== "review") {
    pause();
    reviewRequest++;
  }
  page = next;
  document.body.dataset.page = page;
  for (const id of pages) $(id).hidden = id !== page;
  document.querySelectorAll("nav button").forEach(button => {
    if (button.dataset.page === page) button.setAttribute("aria-current", "page");
    else button.removeAttribute("aria-current");
  });
  document.querySelector("main").scrollTop = 0;
  if (page === "history") refreshLaps();
  if (page === "tracks") populateTracks();
  if (page === "live") drawVisible();
}

function setClean(value) {
  clean = value;
  document.body.classList.toggle("clean", clean);
  $("restore").hidden = !clean;
}

function expand(id) {
  const panel = id === "lap-map" ? $("review-map-card") : $(id);
  if (!panel) return;
  closeExpanded();
  restorePanel = [panel, panel.parentNode, panel.nextSibling];
  const name = panel.querySelector("h2")?.textContent || "赛道走线与回放";
  $("expanded-title").textContent = name;
  $("expanded-content").append(panel);
  $("expanded").hidden = false;
  drawVisible();
}

function closeExpanded() {
  if (!restorePanel) return;
  const [panel, parent, next] = restorePanel;
  parent.insertBefore(panel, next);
  restorePanel = null;
  $("expanded").hidden = true;
  requestAnimationFrame(drawVisible);
}

async function api(path, options) {
  const response = await fetch("/api/" + path, { cache: "no-store", ...options });
  const result = await response.json();
  if (!response.ok) throw new Error(result.error || "读取失败");
  return result;
}

function notice(text) {
  clearTimeout(noticeTimer);
  $("notice").textContent = text;
  $("notice").hidden = false;
  noticeTimer = setTimeout(() => { $("notice").hidden = true; }, 3100);
}

async function manage(action, complete) {
  try {
    await api("manage", { method: "POST", headers: { "X-Pitwall": "iphone" }, body: action });
    if (complete) await complete();
  } catch (error) { notice(error.message); }
}

function configureSettings() {
  $("theme").value = pref.theme;
  $("theme").onchange = () => {
    pref.theme = $("theme").value;
    save("theme", pref.theme);
    applySettings();
  };
  $("borderless").checked = pref.borderless;
  $("borderless").onchange = () => {
    pref.borderless = $("borderless").checked;
    save("borderless", pref.borderless);
    applySettings();
  };
  $("slip-alert").checked = pref.slip;
  $("slip-alert").onchange = () => {
    pref.slip = $("slip-alert").checked;
    save("slip", pref.slip);
    if (!pref.slip) slip(false);
  };
  $("demo").onchange = () => { demo = $("demo").checked; slip(false); };
  for (const id of ["record", "log"]) $(id).onchange = () => manage(
    "record:" + Number($("record").checked) + ":" + Number($("log").checked)
  );
  for (const [id, title] of Object.entries(modules)) {
    const label = document.createElement("label");
    label.className = "setting";
    label.textContent = title;
    const toggle = document.createElement("input");
    toggle.type = "checkbox";
    toggle.checked = pref.modules[id] !== false;
    toggle.onchange = () => {
      pref.modules[id] = toggle.checked;
      save("modules", pref.modules);
      applySettings();
    };
    label.append(toggle);
    $("modules").append(label);
  }
  $("photo").onchange = customPhoto;
  $("reset-photo").onclick = () => {
    if (selectedCar == null) return;
    save("photo." + selectedCar, null);
    showCarImage(selectedCar, true);
  };
  applySettings();
}

function applySettings() {
  document.documentElement.dataset.theme = pref.theme;
  document.body.classList.toggle("borderless", pref.borderless);
  document.querySelectorAll("[data-module]").forEach(element => {
    element.hidden = pref.modules[element.dataset.module] === false;
  });
  const style = getComputedStyle(document.documentElement);
  colors = Object.fromEntries(["bg", "surface", "line", "text", "muted", "accent", "gas",
    "brake", "coast", "compare", "road", "edge"].map(id => [id, style.getPropertyValue("--" + id).trim()]));
  requestAnimationFrame(drawVisible);
}

async function customPhoto() {
  const file = $("photo").files[0], car = selectedCar;
  $("photo").value = "";
  if (!file || car == null) return;
  const url = URL.createObjectURL(file);
  try {
    const image = new Image();
    image.src = url;
    await image.decode();
    const canvas = document.createElement("canvas");
    const scale = Math.min(1, 400 / Math.max(image.naturalWidth, image.naturalHeight));
    canvas.width = Math.max(1, Math.round(image.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(image.naturalHeight * scale));
    canvas.getContext("2d").drawImage(image, 0, 0, canvas.width, canvas.height);
    if (!save("photo." + car, canvas.toDataURL("image/webp", .86))) throw new Error("手机存储空间不足");
    if (car === selectedCar) showCarImage(car, true);
  } catch (error) { notice(error.message || "无法读取这张图片"); }
  finally { URL.revokeObjectURL(url); }
}

function showCarImage(car, force = false) {
  if (car === photoKey && !force) return;
  photoKey = car;
  const image = $("car-image");
  const fallback = "/car-top/default.png";
  image.onerror = () => {
    image.onerror = null;
    image.src = fallback;
  };
  image.src = read("photo." + car, null) || (car == null ? fallback : "/car-top/" + car + ".png");
}

async function poll() {
  const started = performance.now(), requestedDemo = demo;
  try {
    const result = await api("live" + (requestedDemo ? "?demo=1" : ""), { signal: timeoutSignal() });
    if (requestedDemo === demo) {
      lastSeen = performance.now();
      updateLive(result);
    }
  } catch {
    slip(false);
    $("connection").textContent = "转发器断开";
    $("connection").dataset.state = "hold";
  }
  const period = page === "live" && !document.hidden ? 50 : 650;
  setTimeout(poll, Math.max(10, period - (performance.now() - started)));
}

function timeoutSignal() {
  if (typeof AbortSignal.timeout === "function") return AbortSignal.timeout(1800);
  const controller = new AbortController();
  setTimeout(() => controller.abort(), 1800);
  return controller.signal;
}

function updateLive(result) {
  live = result;
  const { status } = result;
  $("connection").textContent = result.storageError ? "圈速存储异常" : result.badPacket
    ? "数据包 " + result.badPacket + " B · 请选 Dash"
    : { hold: "已保留最后一帧", waiting: "等待游戏", live: "实时", demo: "演示" }[status];
  $("connection").dataset.state = status;
  $("record").checked = result.recording;
  $("log").checked = result.details;
  slip(page === "live" && !document.hidden && result.slip && pref.slip);
  if (revision !== result.revision && page === "history") refreshLaps();
  revision = result.revision;
  if (result.carId !== selectedCar) {
    selectedCar = result.carId;
    $("photo-label").textContent = result.car ? "更换顶视图 · " + result.car : "上传当前车型顶视图";
    $("photo").disabled = $("reset-photo").disabled = selectedCar == null;
    showCarImage(selectedCar);
  }
  if (page !== "live") return;
  $("car").textContent = result.car ?? "等待遥测";
  $("track").textContent = result.track ?? "极限竞速 Motorsport";
  const ratio = finite(result.rpm) && result.maxRpm > 0 ? result.rpm / result.maxRpm : 0;
  [...$("shift").children].forEach((light, i) => light.classList.toggle("on", ratio >= .6 + i * .032));
  $("speed").textContent = format(result.speed);
  $("gear").textContent = result.gear === 0 ? "R" : result.gear === 255 ? "N" : result.gear ?? "—";
  $("rpm").textContent = format(result.rpm, 0, " rpm");
  $("rpm-bar").value = ratio;
  $("power").textContent = format(result.power, 0, " kW");
  $("torque").textContent = format(result.torque, 0, " Nm");
  $("fuel").textContent = format(finite(result.fuel) ? result.fuel * 100 : null, 0, "%");
  for (const [index, name] of ["throttle", "brake"].entries()) {
    const value = result.pedals?.[index];
    $(name).textContent = format(value, 0, "%");
    $(name + "-bar").value = value ?? 0;
  }
  $("lap-number").textContent = result.lap == null ? "当前圈" : "当前圈 · " + (result.lap + 1);
  $("timer").textContent = time(result.time * 1000);
  $("previous").textContent = time(result.previous * 1000);
  $("best").textContent = time(result.best * 1000);
  $("total-g").textContent = format(result.g?.[2], 2, " G");
  for (let i = 0; i < 4; i++) renderWheel(i, result.wheels?.[i], status === "live" || status === "demo");
  if (liveMap.trackId !== result.trackId) loadLiveMap(result.trackId);
  drawG();
  drawMap(liveMap);
}

let slipTimer;
function slip(on) {
  document.body.classList.toggle("slipping", Boolean(on));
  clearTimeout(slipTimer);
  if (on) slipTimer = setTimeout(() => {
    if (performance.now() - lastSeen >= 100) document.body.classList.remove("slipping");
  }, 130);
}

function renderWheel(index, data, active) {
  const item = $("wheel" + index);
  const [temperature, remaining, slipRatio, , kerb] = data ?? [];
  const sliding = Math.abs(slipRatio) > 1;
  item.children[1].textContent = format(temperature, 0, "°C");
  item.children[2].value = remaining ?? 0;
  const state = sliding ? "滑移" : kerb ? "路肩" : finite(temperature) ? "抓地" : "";
  item.lastChild.textContent = [format(finite(remaining) ? remaining * 100 : null, 0, "%"), state].filter(Boolean).join(" · ");
  item.classList.toggle("sliding", sliding && active);
  item.classList.toggle("cool", temperature > 0 && temperature < 65);
  item.classList.toggle("hot", temperature >= 105);
}

const finite = Number.isFinite;
function format(value, places = 0, suffix = "") { return finite(value) ? value.toFixed(places) + suffix : "—"; }
function time(ms, zero = false) {
  if (!finite(ms) || ms < 0 || (ms === 0 && !zero)) return "—";
  const n = Math.round(ms);
  return Math.floor(n / 60000) + ":" + String(Math.floor(n / 1000) % 60).padStart(2, "0")
    + "." + String(n % 1000).padStart(3, "0");
}

async function refreshLaps() {
  try {
    laps = await api("laps");
    const current = new Set(laps.map(row => row.id));
    for (const id of selected) if (!current.has(id)) selected.delete(id);
    filterOptions($("track-filter"), "track");
    filterOptions($("car-filter"), "car");
    renderLaps();
  } catch (error) { notice(error.message); }
}

function filterOptions(select, key) {
  const value = select.value;
  const options = new Map(laps.map(row => [String(row[key + "Id"]), row[key]]));
  select.replaceChildren(new Option("全部", ""));
  [...options].sort((a, b) => a[1].localeCompare(b[1])).forEach(
    ([id, label]) => select.append(new Option(label, id))
  );
  if (options.has(value)) select.value = value;
}

function filteredLaps() {
  const track = $("track-filter").value, car = $("car-filter").value;
  const rows = laps.filter(row => (!track || track === String(row.trackId)) && (!car || car === String(row.carId)));
  if (!$("best-filter").checked) return rows;
  const winners = new Map();
  for (const row of rows) {
    const key = row.trackId + "/" + row.carId;
    if (!winners.has(key) || winners.get(key).ms > row.ms) winners.set(key, row);
  }
  return [...winners.values()].sort((a, b) => b.id - a.id);
}

function element(tag, text, style) {
  const node = document.createElement(tag);
  if (text) node.textContent = text;
  if (style) node.className = style;
  return node;
}

function renderLaps() {
  const list = $("lap-list");
  const rows = filteredLaps();
  const visible = new Set(rows.map(row => row.id));
  for (const id of selected) if (!visible.has(id)) selected.delete(id);
  $("delete-laps").disabled = selected.size === 0;
  $("delete-laps").textContent = selected.size ? "删除选中 (" + selected.size + ")" : "删除选中";
  $("select-shown").disabled = rows.length === 0;
  $("keep-best").disabled = laps.length === 0;
  list.replaceChildren();
  if (rows.length === 0) {
    list.append(element("p", laps.length ? "当前筛选没有圈速。" : "跑完一圈后，圈速会自动保存在这里。", "muted"));
    return;
  }
  const fragment = document.createDocumentFragment();
  for (const row of rows) {
    const item = element("div", "", "lap-row");
    const checkbox = element("input");
    checkbox.type = "checkbox";
    checkbox.checked = selected.has(row.id);
    checkbox.setAttribute("aria-label", "选择第 " + row.lap + " 圈 " + time(row.ms));
    checkbox.onchange = () => {
      if (checkbox.checked) selected.add(row.id);
      else selected.delete(row.id);
      $("delete-laps").disabled = selected.size === 0;
      $("delete-laps").textContent = selected.size ? "删除选中 (" + selected.size + ")" : "删除选中";
    };
    const button = element("button");
    button.type = "button";
    button.append(element("strong", row.track), element("strong", time(row.ms), "lap-ms"),
      element("small", row.car), element("small", "第 " + row.lap + " 圈"),
      element("small", new Date(row.date).toLocaleString()),
      element("small", row.complete ? "完整走线" : row.samples ? "部分走线" : "圈速"));
    button.onclick = () => openLap(row.id);
    item.append(checkbox, button);
    fragment.append(item);
  }
  list.append(fragment);
}

async function openLap(id, compare = 0, keepView = false) {
  const ticket = ++reviewRequest, priorPage = page;
  try {
    const next = await api("lap?id=" + id + "&compare=" + compare);
    if (ticket !== reviewRequest || page !== priorPage) return;
    pause();
    review = next;
    if (!keepView) {
      cursor = 0;
      follow = false;
      referenceMode = false;
      resetMap(lapMap, false);
      showPage("review");
      $("review-scroll").scrollTop = 0;
    }
    const { lap, comparison } = review;
    $("review-title").textContent = lap.track + " · " + lap.car;
    $("review-time").textContent = time(lap.ms);
    const delta = comparison ? comparison.ms - lap.ms : null;
    $("review-status").textContent = [
      lap.complete ? "完整驾驶记录" : lap.samples ? "部分驾驶记录" : "仅圈速",
      delta == null ? "" : "对比 " + (delta >= 0 ? "+" : "−") + format(Math.abs(delta) / 1000, 3, " 秒")
    ].filter(Boolean).join(" · ");
    $("compare").replaceChildren(new Option("无", ""));
    laps.filter(row => row.trackId === lap.trackId && row.id !== lap.id && row.samples > 0).forEach(row => {
      $("compare").append(new Option(time(row.ms) + " · " + row.car + " · 第 " + row.lap + " 圈", row.id));
    });
    $("compare").value = compare ? String(compare) : "";
    document.querySelector(".line.comparison").hidden = !comparison;
    configureLapMap();
    if (!keepView || !charts.length) buildCharts();
    updatePlayback();
  } catch (error) { notice(error.message); }
}

function configureLapMap() {
  const primary = review.log?.samples, secondary = review.other?.samples, map = review.map;
  const hasDrive = primary?.length > 1 || secondary?.length > 1;
  const hasReference = map.source && !map.aligned && hasDrive;
  $("reference").hidden = !hasReference;
  $("reference").textContent = referenceMode ? "返回驾驶走线" : "查看赛道参考";
  const road = map.aligned || referenceMode || !hasDrive ? map : null;
  setMap(lapMap, road, referenceMode ? null : review.log, referenceMode ? null : review.other);
  $("map-source").textContent = road?.source ?? (hasReference ? "驾驶走线 · 待对齐" : hasDrive ? "驾驶走线" : "没有走线");
  $("map-legend").hidden = !hasDrive || referenceMode;
  $("playback").hidden = !primary?.length || referenceMode;
}

function duration() { return (review?.lap.ms ?? 0) / 1000; }

function play() {
  if (playing) { pause(); return; }
  if (!review?.log.samples?.length || referenceMode) return;
  if (cursor >= duration() || cursor < 0) cursor = 0;
  lapMap.x = lapMap.y = 0;
  playing = follow = true;
  previousTick = 0;
  $("play").textContent = "Ⅱ";
  $("play").setAttribute("aria-label", "暂停");
  animation = requestAnimationFrame(tick);
}

function pause() {
  playing = false;
  cancelAnimationFrame(animation);
  $("play").textContent = "▶";
  $("play").setAttribute("aria-label", "播放");
}

function tick(now) {
  if (!playing) return;
  if (previousTick) cursor = Math.min(duration(), cursor + (now - previousTick) / 1000 * Number($("rate").value));
  previousTick = now;
  updatePlayback();
  if (cursor < duration()) animation = requestAnimationFrame(tick);
  else pause();
}

function updatePlayback() {
  $("seek").value = duration() > 0 ? Math.round(cursor / duration() * 1000) : 0;
  $("play-time").textContent = time(cursor * 1000, true);
  drawVisible();
}

function sampleIndex(samples, seconds) {
  let low = 0, high = samples.length - 1;
  while (low < high) {
    const middle = Math.floor((low + high) / 2);
    if (samples[middle][0] < seconds) low = middle + 1;
    else high = middle;
  }
  return low;
}

function playPoint() {
  const samples = review?.log?.samples;
  if (!samples?.length || referenceMode) return null;
  const index = sampleIndex(samples, cursor);
  const b = samples[index], a = samples[index - 1];
  if (!a || lapMap.breaks.has(index) || b[0] === a[0]) return [b[1], b[3]];
  const t = Math.max(0, Math.min(1, (cursor - a[0]) / (b[0] - a[0])));
  return [a[1] + (b[1] - a[1]) * t, a[3] + (b[3] - a[3]) * t];
}

async function fetchTrack(id) {
  if (!(id >= 0)) return {};
  if (!trackCache.has(id)) {
    trackCache.set(id, api("track?id=" + id).catch(error => {
      trackCache.delete(id);
      throw error;
    }));
  }
  return trackCache.get(id);
}

async function loadLiveMap(id) {
  liveMap.trackId = id;
  setMap(liveMap, null);
  $("live-map-label").textContent = "等待赛道";
  try {
    const map = await fetchTrack(id);
    if (liveMap.trackId !== id) return;
    setMap(liveMap, map);
    $("live-map-label").textContent = map.source ?? (id >= 0 ? "无赛道地图" : "等待赛道");
    drawMap(liveMap);
  } catch { if (liveMap.trackId === id) $("live-map-label").textContent = "无法加载赛道图"; }
}

async function populateTracks() {
  if ($("track-picker").options.length) return;
  try {
    const tracks = await api("tracks");
    tracks.sort((a, b) => a.name.localeCompare(b.name)).forEach(row => $("track-picker").append(new Option(row.name, row.id)));
    if (live.trackId >= 0 && tracks.some(row => row.id === live.trackId)) $("track-picker").value = live.trackId;
    await loadGallery();
  } catch (error) { notice(error.message); }
}

async function loadGallery() {
  const picker = $("track-picker"), id = Number(picker.value);
  $("gallery-title").textContent = picker.selectedOptions[0]?.textContent ?? "";
  try {
    const map = await fetchTrack(id);
    if (id !== Number(picker.value)) return;
    setMap(galleryMap, map);
    $("gallery-source").textContent = map.source ?? "没有可用地图";
    resetMap(galleryMap);
  } catch (error) { notice(error.message); }
}

function sizeCanvas(canvas) {
  if (!canvas.clientWidth || !canvas.clientHeight) return null;
  const width = canvas.clientWidth, height = canvas.clientHeight, scale = Math.min(3, devicePixelRatio || 1);
  const pixels = [Math.round(width * scale), Math.round(height * scale)];
  if (canvas.width !== pixels[0] || canvas.height !== pixels[1]) {
    canvas.width = pixels[0];
    canvas.height = pixels[1];
  }
  const ctx = canvas.getContext("2d");
  ctx.setTransform(scale, 0, 0, scale, 0, 0);
  ctx.clearRect(0, 0, width, height);
  return { ctx, width, height };
}

function drawVisible() {
  if (!colors) return;
  if (page === "live") { drawG(); drawMap(liveMap); }
  if (page === "tracks") drawMap(galleryMap);
  if (page === "review" && review) {
    drawMap(lapMap);
    for (const chart of charts) drawChart(chart);
  }
}

function drawG() {
  const canvas = sizeCanvas($("g-plot"));
  if (!canvas) return;
  const { ctx, width, height } = canvas;
  const x = width / 2, y = height / 2, step = Math.min(x, y) * .43;
  ctx.lineWidth = 1;
  ctx.strokeStyle = colors.line;
  ctx.beginPath();
  for (const factor of [.5, 1, 1.5, 2]) {
    ctx.moveTo(x + step * factor, y);
    ctx.arc(x, y, step * factor, 0, 2 * Math.PI);
  }
  ctx.moveTo(x - 2.1 * step, y); ctx.lineTo(x + 2.1 * step, y);
  ctx.moveTo(x, y - 2.1 * step); ctx.lineTo(x, y + 2.1 * step);
  ctx.stroke();
  const axis = (v, center) => center + Math.max(-2.08, Math.min(2.08, v)) * step;
  let i = 0;
  for (const point of live.trail ?? []) {
    if (!point.every(finite)) continue;
    ctx.globalAlpha = .18 + .55 * i++ / live.trail.length;
    dot(ctx, axis(point[0], x), axis(-point[1], y), 2.3, colors.accent);
  }
  ctx.globalAlpha = 1;
  if (finite(live.g?.[0]) && finite(live.g?.[1])) {
    dot(ctx, axis(live.g[0], x), axis(-live.g[1], y), 5, colors.accent);
  }
}

function dot(ctx, x, y, radius, color) {
  ctx.beginPath();
  ctx.arc(x, y, radius, 0, 2 * Math.PI);
  ctx.fillStyle = color;
  ctx.fill();
}

function MapViewConfig(id) {
  this.canvas = $(id);
  this.zoom = 1;
  this.x = this.y = 0;
}

function resetMap(map, redraw = true) {
  map.zoom = 1;
  map.x = map.y = 0;
  if (redraw) drawMap(map);
}

function setMap(view, layout, log, other) {
  view.breaks = new Set(log?.gaps);
  const bounds = [Infinity, Infinity, -Infinity, -Infinity];
  const road = new Path2D(), edge = new Path2D(), guide = new Path2D();
  const lanes = { gas: new Path2D(), coast: new Path2D(), brake: new Path2D(), compare: new Path2D() };
  const aspect = layout?.world ? 1 : layout?.aspect || 1;
  let position = false;
  const add = (x, y) => {
    bounds[0] = Math.min(bounds[0], x);
    bounds[1] = Math.min(bounds[1], y);
    bounds[2] = Math.max(bounds[2], x);
    bounds[3] = Math.max(bounds[3], y);
    position = true;
  };
  const traverse = (path, points, close) => {
    for (let i = 0; i < points.length; i += 2) {
      const x = points[i] * aspect, y = points[i + 1];
      add(x, y);
      if (i === 0) path.moveTo(x, y);
      else path.lineTo(x, y);
    }
    if (close) path.closePath();
  };
  if (layout?.road) {
    let previous;
    for (const row of layout.road) {
      if (row && previous) {
        road.moveTo(previous[0], previous[1]); road.lineTo(row[0], row[1]);
        road.lineTo(row[2], row[3]); road.lineTo(previous[2], previous[3]); road.closePath();
        edge.moveTo(previous[0], previous[1]); edge.lineTo(row[0], row[1]);
        edge.moveTo(previous[2], previous[3]); edge.lineTo(row[2], row[3]);
      }
      if (row) { add(row[0], row[1]); add(row[2], row[3]); }
      previous = row;
    }
  } else if (layout?.contours?.length) {
    for (const ring of layout.contours) {
      traverse(road, ring, true);
      traverse(edge, ring, true);
    }
  } else if (layout?.guide?.length) traverse(guide, layout.guide, false);
  const path = (detail, comparison, breaks) => {
    let last, lastLane;
    for (const [index, sample] of (detail?.samples ?? []).entries()) {
      if (!finite(sample[1]) || !finite(sample[3])) { last = lastLane = null; continue; }
      const lane = lanes[comparison ? "compare" : sample[9] >= 2 ? "brake" : sample[8] >= 2 ? "gas" : "coast"];
      add(sample[1], sample[3]);
      if (last && !breaks.has(index)) {
        if (lane !== lastLane) lane.moveTo(last[1], last[3]);
        lane.lineTo(sample[1], sample[3]);
        lastLane = lane;
      } else lastLane = null;
      last = sample;
    }
  };
  path(log, false, view.breaks);
  path(other, true, new Set(other?.gaps));
  view.invert = !!(layout?.world || log?.samples || other?.samples);
  view.fillRule = layout?.road ? "nonzero" : "evenodd";
  view.geometry = position ? { bounds, road, edge, guide, lanes } : null;
  view.aligned = layout?.aligned;
}

function drawMap(view) {
  const canvas = sizeCanvas(view.canvas);
  if (!canvas) return;
  const { ctx, width, height } = canvas;
  if (!view.geometry) {
    if (view === lapMap) {
      ctx.fillStyle = colors.muted; ctx.font = "14px sans-serif"; ctx.textAlign = "center";
      ctx.fillText("没有可显示的走线", width / 2, height / 2);
    }
    return;
  }
  const { bounds, road, edge, guide, lanes } = view.geometry;
  const activePoint = view === lapMap ? playPoint() : view === liveMap && view.aligned ? live.position : null;
  const tracked = view === lapMap && follow && activePoint;
  const centerX = tracked ? activePoint[0] : (bounds[0] + bounds[2]) / 2;
  const centerY = tracked ? activePoint[1] : (bounds[1] + bounds[3]) / 2;
  const inset = view === lapMap ? 68 : 12;
  const sx = width / 2 + view.x, sy = height / 2 + view.y;
  const zoom = Math.min((width - 24) / Math.max(.001, bounds[2] - bounds[0]),
    Math.max(32, height - 2 * inset) / Math.max(.001, bounds[3] - bounds[1])) * view.zoom;
  const sign = view.invert ? -1 : 1;
  ctx.save();
  ctx.translate(sx, sy);
  ctx.scale(zoom, zoom * sign);
  ctx.translate(-centerX, -centerY);
  ctx.lineJoin = ctx.lineCap = "round";
  ctx.fillStyle = colors.road;
  ctx.fill(road, view.fillRule);
  const stroke = (path, color, weight, dash = []) => {
    ctx.strokeStyle = colors[color];
    ctx.lineWidth = weight / zoom;
    ctx.setLineDash(dash.map(v => v / zoom));
    ctx.stroke(path);
  };
  stroke(edge, "edge", 1);
  stroke(guide, "edge", 1.5);
  stroke(lanes.gas, "gas", 2);
  stroke(lanes.coast, "coast", 2, [4, 4]);
  stroke(lanes.brake, "brake", 2.35);
  stroke(lanes.compare, "compare", 2.4, [3, 4]);
  ctx.restore();
  if (activePoint?.every(finite)) {
    const x = sx + (activePoint[0] - centerX) * zoom, y = sy + (activePoint[1] - centerY) * zoom * sign;
    dot(ctx, x, y, 5.8, colors.bg);
    dot(ctx, x, y, 4.2, colors.accent);
  }
}

function mapGestures(view) {
  const points = new Map();
  const canvas = view.canvas;
  const coordinates = event => {
    const rect = canvas.getBoundingClientRect();
    return [event.clientX - rect.left - rect.width / 2, event.clientY - rect.top - rect.height / 2];
  };
  const measure = () => {
    const [a, b] = points.values();
    return b ? [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, Math.hypot(a[0] - b[0], a[1] - b[1])] : [...a, 0];
  };
  const zoom = (ratio, x, y, oldX = x, oldY = y) => {
    const next = Math.min(32, Math.max(.7, view.zoom * ratio));
    const factor = next / view.zoom;
    view.x = x - (oldX - view.x) * factor;
    view.y = y - (oldY - view.y) * factor;
    view.zoom = next;
    drawMap(view);
  };
  canvas.addEventListener("pointerdown", event => {
    if (points.size >= 2) return;
    canvas.setPointerCapture(event.pointerId);
    points.set(event.pointerId, coordinates(event));
  });
  canvas.addEventListener("pointermove", event => {
    if (!points.has(event.pointerId)) return;
    const [x, y, length] = measure();
    points.set(event.pointerId, coordinates(event));
    const [newX, newY, newLength] = measure();
    zoom(length > 0 && newLength > 0 ? newLength / length : 1, newX, newY, x, y);
  });
  for (const name of ["pointerup", "pointercancel", "lostpointercapture"]) {
    canvas.addEventListener(name, event => points.delete(event.pointerId));
  }
  canvas.addEventListener("wheel", event => {
    event.preventDefault();
    zoom(Math.exp(-event.deltaY * .0025), ...coordinates(event));
  }, { passive: false });
  canvas.addEventListener("dblclick", event => zoom(1.65, ...coordinates(event)));
}

function buildCharts() {
  for (const chart of charts) resize.unobserve(chart.canvas);
  charts.length = 0;
  $("charts").replaceChildren();
  if (!review.log?.samples?.length && !review.other?.samples?.length) return;
  for (const [index, spec] of chartSpecs.entries()) {
    const panel = element("article", "", "panel chart-card");
    panel.id = "chart-" + index;
    const title = element("h2", spec[0]);
    const legend = element("div", "", "legend");
    for (const [, name, color] of spec[2]) {
      const label = element("span", name);
      label.style.color = "var(--" + color + ")";
      legend.append(label);
    }
    const canvas = element("canvas", "", "data-chart");
    canvas.setAttribute("aria-label", spec[0] + "驾驶曲线");
    panel.append(title, expandButton(panel.id), legend, canvas);
    $("charts").append(panel);
    const chart = { spec, canvas, buffer: document.createElement("canvas") };
    charts.push(chart);
    resize.observe(canvas);
    canvas.addEventListener("click", event => {
      const meters = review?.log?.meters;
      if (!meters?.length) return;
      const fraction = Math.max(0, Math.min(1, (event.offsetX - 38) / (canvas.clientWidth - 48)));
      const target = meters[meters.length - 1] * fraction;
      let lo = 0, hi = meters.length - 1;
      while (lo < hi) {
        const k = (lo + hi) >> 1;
        if (meters[k] < target) lo = k + 1;
        else hi = k;
      }
      pause();
      cursor = review.log.samples[lo][0];
      updatePlayback();
    });
  }
}

function drawChart(chart) {
  const canvas = sizeCanvas(chart.canvas);
  if (!canvas) return;
  const { ctx, width, height } = canvas;
  const { buffer, spec } = chart;
  const primary = review.log.samples ? review.log : review.other;
  const total = primary.meters[primary.meters.length - 1] || 1;
  const x = meters => 38 + meters / total * (width - 48);
  if (buffer.width !== chart.canvas.width || buffer.height !== chart.canvas.height ||
      chart.lastReview !== review || chart.lastColors !== colors) {
    buffer.width = chart.canvas.width;
    buffer.height = chart.canvas.height;
    chart.lastReview = review;
    chart.lastColors = colors;
    plotChart(buffer.getContext("2d"), spec, x, width, height, total, buffer.width / width);
  }
  ctx.drawImage(buffer, 0, 0, width, height);
  if (review.log.samples) {
    const index = sampleIndex(review.log.samples, cursor);
    ctx.beginPath();
    const marker = x(primary.meters[index]);
    ctx.moveTo(marker, 4);
    ctx.lineTo(marker, height - 19);
    ctx.strokeStyle = colors.edge;
    ctx.stroke();
  }
}

function plotChart(ctx, spec, x, width, height, total, scale) {
  const [, unit, series, range] = spec;
  const sets = [];
  if (review.log.samples) sets.push([review.log, review.log.meters, false]);
  if (review.other?.samples) sets.push([review.other, review.otherMeters ?? review.other.meters, true]);
  let min = range?.[0] ?? Infinity, max = range?.[1] ?? -Infinity;
  if (!range) {
    for (const [log] of sets) for (const row of log.samples) for (const [field] of series) {
      if (finite(row[field])) { min = Math.min(min, row[field]); max = Math.max(max, row[field]); }
    }
  }
  if (!finite(min)) { min = 0; max = 1; }
  if (max <= min) { max = min + 1; }
  const y = metric => 9 + (max - metric) / (max - min) * (height - 34);
  ctx.scale(scale, scale);
  ctx.font = "10px sans-serif";
  for (let i = 0; i <= 3; i++) {
    const value = min + (max - min) * i / 3, line = y(value);
    ctx.strokeStyle = colors.line;
    ctx.beginPath();
    ctx.moveTo(38, line); ctx.lineTo(width - 10, line); ctx.stroke();
    ctx.fillStyle = colors.muted;
    ctx.fillText(format(value, Math.abs(max - min) < 8 ? 1 : 0), 2, line + 3);
  }
  ctx.fillText(unit, 2, height - 5);
  ctx.textAlign = "right";
  ctx.fillText(total >= 1000 ? format(total / 1000, 2, " km") : format(total, 0, " m"), width - 10, height - 5);
  ctx.save();
  ctx.beginPath();
  ctx.rect(38, 0, width - 48, height - 18);
  ctx.clip();
  for (const [log, positions, comparing] of sets) {
    const gaps = new Set(log.gaps);
    for (const [seriesIndex, [field, , color]] of series.entries()) {
      ctx.beginPath();
      let drawing = false;
      for (const [i, row] of log.samples.entries()) {
        const metric = row[field], distance = positions[i];
        if (!finite(metric) || !finite(distance)) { drawing = false; continue; }
        if (drawing && !gaps.has(i)) ctx.lineTo(x(distance), y(metric));
        else ctx.moveTo(x(distance), y(metric));
        drawing = true;
      }
      ctx.strokeStyle = colors[comparing ? "compare" : color];
      ctx.lineWidth = comparing ? 1.5 : 1.7;
      ctx.setLineDash(comparing ? [3 + seriesIndex * 3, 3] : []);
      ctx.stroke();
    }
  }
  ctx.restore();
}

initialize();
