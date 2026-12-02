const tabs = Array.from(document.querySelectorAll(".gallery-tabs [role='tab']"));

function selectTab(target) {
  for (const tab of tabs) {
    const selected = tab === target;
    tab.setAttribute("aria-selected", String(selected));
    tab.tabIndex = selected ? 0 : -1;
    document.getElementById(tab.getAttribute("aria-controls")).hidden = !selected;
  }
}

for (const [index, tab] of tabs.entries()) {
  tab.addEventListener("click", () => selectTab(tab));
  tab.addEventListener("keydown", (event) => {
    const next = {
      ArrowLeft: tabs[(index + tabs.length - 1) % tabs.length],
      ArrowRight: tabs[(index + 1) % tabs.length],
      Home: tabs[0],
      End: tabs[tabs.length - 1],
    }[event.key];
    if (!next) return;
    event.preventDefault();
    selectTab(next);
    next.focus();
  });
}

async function loadLatestRelease() {
  const repository = "https://github.com/Null9797/HaloKids";
  const timeout = new AbortController();
  const timer = setTimeout(() => timeout.abort(), 4500);
  try {
    const result = await fetch("https://api.github.com/repos/Null9797/HaloKids/releases/latest", {
      headers: { Accept: "application/vnd.github+json" },
      signal: timeout.signal,
    });
    if (!result.ok) return;
    const release = await result.json();
    const tag = release.tag_name;
    if (release.draft || release.prerelease || typeof tag !== "string" ||
        !/^v(?:0|[1-9]\d{0,5})(?:\.(?:0|[1-9]\d{0,5})){2}$/.test(tag) ||
        !Array.isArray(release.assets)) return;
    const version = tag.slice(1);
    const hasAsset = (name) => release.assets.some((asset) => asset.name === name && asset.state === "uploaded");
    const apk = "HaloKids-" + version + ".apk";
    if (!hasAsset(apk)) return;
    const download = repository + "/releases/download/" + tag + "/";
    const source = "HaloKids-" + version + "-source.zip";
    for (const link of document.querySelectorAll("[data-apk]")) link.href = download + apk;
    for (const label of document.querySelectorAll("[data-version]")) label.textContent = tag + " 正式版";
    document.querySelector("[data-checksum]").href = hasAsset("SHA256SUMS.txt")
      ? download + "SHA256SUMS.txt" : repository + "/releases/tag/" + tag;
    document.querySelector("[data-source]").href = hasAsset(source)
      ? download + source : repository + "/archive/refs/tags/" + tag + ".zip";
  } catch {
    // The bundled release links are usable when GitHub's API is unavailable.
  } finally {
    clearTimeout(timer);
  }
}

const copyQuarkButton = document.querySelector("[data-copy-quark]");
if (copyQuarkButton) {
  const share = document.getElementById("quark-share");
  const status = document.getElementById("quark-copy-status");
  copyQuarkButton.hidden = false;
  copyQuarkButton.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(share.value);
      status.textContent = "已复制。打开夸克网盘 App 即可使用。";
    } catch {
      share.focus();
      share.select();
      status.textContent = "已选中分享内容，请复制后打开夸克网盘 App。";
    }
  });
}

loadLatestRelease();
