(function () {
  "use strict";

  const REPO_SLUG = "RoxyBasicNeedBot/Krypton-Player";
  const CACHE_KEY = "krypton_release_cache_v2";
  const CACHE_TTL_MS = 15 * 60 * 1000;

  const TOUR_SLIDES = [
    {
      tabIdx: 0,
      img: "./assets/screenshots/gestures.webp",
      miniTitle: "Starry Night • 4K HDR MV",
      miniSub: "Swipe HUD & 2.0x Boost",
      descTitle: "Swipe HUD & 2.0x Turbo Boost",
      descText: "Pure AMOLED vertical brightness & volume gestures, double-tap seek, and instant press-and-hold 2.0x playback acceleration.",
      progress: "42%",
    },
    {
      tabIdx: 1,
      img: "./assets/screenshots/explore.webp",
      miniTitle: "Explore • TMDB Discovery",
      miniSub: "Trending Movies & Anime",
      descTitle: "Netflix-Meets-TMDb Explore Hub",
      descText: "Curated movies, shows, anime, unified cast bios, trailers, ratings, and persistent floating mini-player controls.",
      progress: "66%",
    },
    {
      tabIdx: 2,
      img: "./assets/screenshots/telegram-cloud.webp",
      miniTitle: "Telegram Cloud • MTProto",
      miniSub: "Direct Zero-Storage Stream",
      descTitle: "Telegram Cloud Cinema",
      descText: "Play full movies, episodes, and continuous vertical channel Reels straight via Native TDLib MTProto 2.0.",
      progress: "84%",
    },
    {
      tabIdx: 3,
      img: "./assets/screenshots/power-tools.webp",
      miniTitle: "Power Tools • Lyrics & X-Ray",
      miniSub: "Shazam ID • Clip Maker",
      descTitle: "Creative Power Tools & Synced Lyrics",
      descText: "Real-time floating karaoke .lrc overlay, Amazon X-Ray trivia, Shazam song detection, 10s lossless clips & MP3 ringtones.",
      progress: "94%",
    },
  ];

  const state = {
    stats: { stars: 17, forks: 10, watchers: 5, total_downloads: 0, latest_tag: "v0.16.88" },
    releases: [],
    selectedTag: "",
    platformFilter: "all",
    visitorOS: detectVisitorOS(),
    tourIdx: 0,
    tourAuto: null,
    tourPlaying: true,
  };

  function detectVisitorOS() {
    const ua = (navigator.userAgent || "").toLowerCase();
    const plat = (navigator.platform || "").toLowerCase();
    if (/android/.test(ua)) return "android";
    if (/iphone|ipad|ipod/.test(ua)) return "ios";
    if (/win/.test(ua) || /win/.test(plat)) return "windows";
    if (/mac/.test(ua) || /mac/.test(plat)) return "macos";
    if (/linux|x11/.test(ua) || /linux/.test(plat)) return "linux";
    return "android";
  }

  function classifyAssetPlatform(name) {
    const low = String(name || "").toLowerCase();
    if (low.endsWith(".apk") || low.endsWith(".aab")) return "android";
    if (low.endsWith(".ipa") || (low.endsWith(".zip") && (low.includes("ios") || low.includes("iphone")))) return "ios";
    if (
      low.endsWith(".flatpak") ||
      low.endsWith(".snap") ||
      low.endsWith(".deb") ||
      low.endsWith(".rpm") ||
      low.endsWith(".appimage") ||
      (low.includes("linux") && (low.endsWith(".tar.xz") || low.endsWith(".tar.gz") || low.endsWith(".zip")))
    ) {
      return "linux";
    }
    if (
      low.endsWith(".dmg") ||
      low.endsWith(".pkg") ||
      ((low.includes("macos") || low.includes("darwin") || low.includes("-mac-")) &&
        (low.endsWith(".zip") || low.endsWith(".tar.gz") || low.endsWith(".tar.xz")))
    ) {
      return "macos";
    }
    if (
      low.endsWith(".exe") ||
      low.endsWith(".msi") ||
      low.endsWith(".msix") ||
      low.endsWith(".msixbundle") ||
      ((low.includes("-win-") || low.includes("-win32") || low.includes("-win64") || low.includes("windows")) &&
        (low.endsWith(".zip") || low.endsWith(".tar.gz")))
    ) {
      return "windows";
    }
    return "other";
  }

  function isInstallableAsset(name) {
    const low = String(name || "").toLowerCase();
    if (!low) return false;
    if (/\.(sha256|sha256sum|sig|asc|idsig|blockmap|txt|png|jpg|jpeg|webp|gif|svg)$/.test(low)) return false;
    if (low.endsWith(".zip") && !/(win|mac|darwin|ios|linux|portable|setup)/.test(low)) return false;
    return /\.(apk|aab|ipa|flatpak|snap|deb|rpm|appimage|exe|msi|msix|msixbundle|dmg|pkg|zip|tar\.xz|tar\.gz)$/.test(low);
  }

  function describeAsset(asset) {
    const low = asset.name.toLowerCase();
    if (low.endsWith(".apk")) {
      if (low.includes("arm64")) return { title: "Android APK (arm64-v8a)", recommended: true, order: 1 };
      if (low.includes("universal")) return { title: "Android APK (Universal)", recommended: false, order: 2 };
      if (low.includes("armeabi-v7a")) return { title: "Android APK (32-bit ARMv7)", recommended: false, order: 3 };
      return { title: "Android APK", recommended: false, order: 4 };
    }
    if (low.endsWith(".aab")) return { title: "Android App Bundle (.aab)", recommended: false, order: 5 };
    if (low.endsWith(".exe")) return { title: "Windows Per-User Setup (.exe)", recommended: true, order: 10 };
    if (low.endsWith(".msix") || low.endsWith(".msixbundle")) return { title: "Microsoft Store Package (.msix)", recommended: false, order: 11 };
    if (low.endsWith(".msi")) return { title: "Windows Installer (.msi)", recommended: false, order: 12 };
    if (low.endsWith(".zip") && low.includes("win")) return { title: "Windows Portable Archive (.zip)", recommended: false, order: 13 };
    if (low.endsWith(".flatpak")) return { title: "Linux Flatpak Bundle (.flatpak)", recommended: true, order: 20 };
    if (low.endsWith(".snap")) return { title: "Ubuntu Snap Package (.snap)", recommended: false, order: 21 };
    if (low.endsWith(".deb")) return { title: "Debian / Ubuntu (.deb)", recommended: false, order: 22 };
    if (low.endsWith(".rpm")) return { title: "Fedora / RHEL (.rpm)", recommended: false, order: 23 };
    if (low.endsWith(".appimage")) return { title: "Linux AppImage", recommended: false, order: 24 };
    if (low.includes("linux") && low.includes(".tar.")) return { title: "Linux Source Archive (.tar.xz)", recommended: false, order: 25 };
    if (low.endsWith(".dmg")) return { title: "macOS Disk Image (.dmg)", recommended: true, order: 30 };
    if (low.endsWith(".pkg")) return { title: "macOS Installer (.pkg)", recommended: false, order: 31 };
    if (low.endsWith(".ipa")) return { title: "iOS Package (.ipa)", recommended: true, order: 40 };
    return { title: asset.name, recommended: false, order: 99 };
  }

  function formatBytes(bytes) {
    const val = Number(bytes || 0);
    if (!val) return "—";
    const units = ["B", "KB", "MB", "GB"];
    let n = val;
    let i = 0;
    while (n >= 1024 && i < units.length - 1) {
      n /= 1024;
      i++;
    }
    return `${n.toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
  }

  function formatDate(iso) {
    if (!iso) return "—";
    try {
      return new Date(iso).toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" });
    } catch {
      return iso.slice(0, 10);
    }
  }

  function pickRecommendedAsset(release, osKey) {
    const assets = (release && release.assets) || [];
    const byOs = assets.filter((a) => a.platform === osKey);
    const pool = byOs.length ? byOs : assets;
    const sorted = [...pool].sort((a, b) => describeAsset(a).order - describeAsset(b).order);
    return sorted[0] || null;
  }

  function showToast(msg) {
    const el = document.getElementById("toast");
    if (!el) return;
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(showToast._timer);
    showToast._timer = setTimeout(() => el.classList.remove("show"), 2200);
  }

  async function copyText(text, toastMsg) {
    try {
      await navigator.clipboard.writeText(text);
      showToast(toastMsg || "Copied to clipboard");
    } catch {
      showToast("Copy blocked by browser");
    }
  }

  // Recursive inline markdown -> DOM renderer so nested **Per-User `.exe` Installer** renders cleanly with zero stray backticks
  function appendInlineNodes(parent, rawText) {
    const tokenRe = /(`[^`]+`|\*\*[^*]+\*\*|\[[^\]]+\]\(https?:\/\/[^)\s]+\)|https?:\/\/[^\s)]+)/g;
    let lastIdx = 0;
    let match;
    while ((match = tokenRe.exec(rawText)) !== null) {
      if (match.index > lastIdx) {
        parent.appendChild(document.createTextNode(rawText.slice(lastIdx, match.index)));
      }
      const tok = match[0];
      if (tok.startsWith("`") && tok.endsWith("`")) {
        const code = document.createElement("code");
        code.textContent = tok.slice(1, -1);
        parent.appendChild(code);
      } else if (tok.startsWith("**") && tok.endsWith("**")) {
        const strong = document.createElement("strong");
        appendInlineNodes(strong, tok.slice(2, -2));
        parent.appendChild(strong);
      } else if (tok.startsWith("[")) {
        const m = /^\[([^\]]+)\]\((https?:\/\/[^)]+)\)$/.exec(tok);
        if (m) {
          const a = document.createElement("a");
          a.href = m[2];
          a.target = "_blank";
          a.rel = "noopener noreferrer";
          a.textContent = m[1];
          parent.appendChild(a);
        }
      } else if (tok.startsWith("http")) {
        const a = document.createElement("a");
        a.href = tok;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        a.textContent = tok;
        parent.appendChild(a);
      }
      lastIdx = tokenRe.lastIndex;
    }
    if (lastIdx < rawText.length) {
      parent.appendChild(document.createTextNode(rawText.slice(lastIdx)));
    }
  }

  function renderReleaseMarkdown(container, markdownText) {
    container.innerHTML = "";
    const lines = String(markdownText || "").split(/\r?\n/);
    let currentList = null;

    function flushList() {
      if (currentList) {
        container.appendChild(currentList);
        currentList = null;
      }
    }

    for (const raw of lines) {
      const s = raw.trim();
      if (!s) {
        flushList();
        continue;
      }
      if (/^<\/?(div|p|span|img|br|hr|table|tr|td|th|tbody|thead)\b[^>]*>/i.test(s)) continue;
      if (/^!\[[^\]]*\]\([^)]+\)$/.test(s)) continue;
      if (/^[-*_]{3,}$/.test(s)) continue;
      if (s.startsWith("|") && s.endsWith("|")) continue;

      if (/^#{1,6}\s+/.test(s)) {
        flushList();
        const headingText = s.replace(/^#{1,6}\s+/, "").trim();
        const h = document.createElement("h4");
        appendInlineNodes(h, headingText);
        container.appendChild(h);
        continue;
      }

      if (/^[-*]\s+/.test(s)) {
        if (!currentList) currentList = document.createElement("ul");
        const li = document.createElement("li");
        appendInlineNodes(li, s.replace(/^[-*]\s+/, ""));
        currentList.appendChild(li);
        continue;
      }

      flushList();
      if (s.startsWith(">")) {
        const bq = document.createElement("blockquote");
        appendInlineNodes(bq, s.replace(/^>+\s*/, ""));
        container.appendChild(bq);
      } else {
        const p = document.createElement("p");
        appendInlineNodes(p, s);
        container.appendChild(p);
      }
    }
    flushList();

    if (!container.childNodes.length) {
      const p = document.createElement("p");
      p.textContent = "Official release build. Pick any package above to download directly from GitHub Releases.";
      container.appendChild(p);
    }
  }

  function getSelectedRelease() {
    if (!state.releases.length) return null;
    return state.releases.find((r) => r.tag_name === state.selectedTag) || state.releases[0];
  }

  function sumDownloads(rel) {
    if (!rel || !rel.assets) return 0;
    return rel.assets.reduce((acc, a) => acc + Number(a.download_count || 0), 0);
  }

  function renderAll() {
    const latest = state.releases.find((r) => !r.prerelease) || state.releases[0] || null;
    const selected = getSelectedRelease();
    const tag = (latest && latest.tag_name) || state.stats.latest_tag || "v0.16.88";

    document.getElementById("navVersionBadge").textContent = tag;
    document.getElementById("heroStatTag").textContent = `${tag} Latest`;
    document.getElementById("heroStatDl").textContent = `${Number(state.stats.total_downloads || 0).toLocaleString()} downloads`;

    // Smart primary hero button
    const heroAsset = latest ? pickRecommendedAsset(latest, state.visitorOS) : null;
    const osTitles = { android: "Android", windows: "Windows", linux: "Linux", macos: "macOS", ios: "iOS" };
    const primaryBtn = document.getElementById("heroPrimaryBtn");
    const primaryLabel = document.getElementById("heroPrimaryLabel");
    const primaryMeta = document.getElementById("heroPrimaryMeta");
    if (heroAsset) {
      primaryBtn.href = heroAsset.browser_download_url;
      primaryLabel.textContent = `Download for ${osTitles[heroAsset.platform] || "Your Device"}`;
      primaryMeta.textContent = `${tag} • ${heroAsset.name} • ${formatBytes(heroAsset.size)}`;
    } else {
      primaryBtn.href = "#download";
      primaryLabel.textContent = "Download Here!";
      primaryMeta.textContent = `${tag} • Direct GitHub CDN`;
    }

    // Mochy-style Platform Download Hero Cards
    const androidAsset = latest ? pickRecommendedAsset(latest, "android") : null;
    const windowsAsset = latest ? pickRecommendedAsset(latest, "windows") : null;
    const linuxAsset = latest ? pickRecommendedAsset(latest, "linux") : null;

    const cardAndroidDl = document.getElementById("cardAndroidDl");
    if (androidAsset) {
      cardAndroidDl.href = androidAsset.browser_download_url;
      document.getElementById("cardAndroidVer").textContent = `${tag} • APK`;
      document.getElementById("cardAndroidMeta").textContent = `${androidAsset.name} • ${formatBytes(androidAsset.size)} • ${Number(androidAsset.download_count || 0).toLocaleString()} dl`;
    }
    const cardWindowsDl = document.getElementById("cardWindowsDl");
    if (windowsAsset) {
      cardWindowsDl.href = windowsAsset.browser_download_url;
      document.getElementById("cardWindowsVer").textContent = `${tag} • EXE / MSIX`;
      document.getElementById("cardWindowsMeta").textContent = `${windowsAsset.name} • ${formatBytes(windowsAsset.size)} • ${Number(windowsAsset.download_count || 0).toLocaleString()} dl`;
    }
    const cardLinuxDl = document.getElementById("cardLinuxDl");
    if (linuxAsset) {
      cardLinuxDl.href = linuxAsset.browser_download_url;
      document.getElementById("cardLinuxVer").textContent = `${tag} • Flatpak / Snap`;
      document.getElementById("cardLinuxMeta").textContent = `${linuxAsset.name} • ${formatBytes(linuxAsset.size)} • ${Number(linuxAsset.download_count || 0).toLocaleString()} dl`;
    }

    // QR direct APK link
    const qrApkLink = document.getElementById("qrDirectApkLink");
    if (androidAsset && qrApkLink) {
      qrApkLink.href = androidAsset.browser_download_url;
      qrApkLink.textContent = `Download APK (${formatBytes(androidAsset.size)})`;
    }

    // Version dropdown
    const select = document.getElementById("versionSelect");
    select.innerHTML = "";
    for (const rel of state.releases) {
      const opt = document.createElement("option");
      opt.value = rel.tag_name;
      const suffix = rel === latest ? " (Latest)" : rel.prerelease ? " (Pre-release)" : "";
      opt.textContent = `${rel.tag_name}${suffix}`;
      if (selected && rel.tag_name === selected.tag_name) opt.selected = true;
      select.appendChild(opt);
    }

    // Packages Table
    const tbody = document.getElementById("packagesTableBody");
    tbody.innerHTML = "";
    const assets = selected ? [...(selected.assets || [])] : [];
    const filtered = assets
      .filter((a) => {
        if (state.platformFilter === "all") return true;
        if (state.platformFilter === "macos") return a.platform === "macos" || a.platform === "ios";
        return a.platform === state.platformFilter;
      })
      .sort((a, b) => describeAsset(a).order - describeAsset(b).order);

    if (!filtered.length) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 6;
      td.style.color = "var(--faint)";
      td.textContent =
        state.platformFilter === "macos"
          ? "No macOS / iOS binaries attached to this tag yet. Switch filter to Android APK, Windows x64, or Linux."
          : "No builds matched this platform filter.";
      tr.appendChild(td);
      tbody.appendChild(tr);
    } else {
      const platLabels = { android: "Android", windows: "Windows x64", linux: "Linux", macos: "macOS", ios: "iOS", other: "Bundle" };
      for (const asset of filtered) {
        const meta = describeAsset(asset);
        const tr = document.createElement("tr");

        const tdName = document.createElement("td");
        const titleDiv = document.createElement("div");
        titleDiv.className = "pkg-name";
        titleDiv.appendChild(document.createTextNode(meta.title));
        if (meta.recommended) {
          const rec = document.createElement("span");
          rec.className = "badge-rec";
          rec.textContent = "Recommended";
          titleDiv.appendChild(rec);
        }
        const subDiv = document.createElement("div");
        subDiv.className = "pkg-sub";
        subDiv.textContent = asset.name;
        tdName.append(titleDiv, subDiv);

        const tdPlat = document.createElement("td");
        const pBadge = document.createElement("span");
        pBadge.className = "badge-plat";
        pBadge.textContent = platLabels[asset.platform] || "Package";
        tdPlat.appendChild(pBadge);

        const tdSize = document.createElement("td");
        tdSize.style.fontFamily = "var(--mono)";
        tdSize.textContent = formatBytes(asset.size);

        const tdCount = document.createElement("td");
        tdCount.style.fontFamily = "var(--mono)";
        tdCount.textContent = Number(asset.download_count || 0).toLocaleString();

        const tdSha = document.createElement("td");
        if (asset.sha256) {
          const shaBtn = document.createElement("button");
          shaBtn.type = "button";
          shaBtn.className = "sha-btn press";
          shaBtn.title = `Copy full SHA-256: ${asset.sha256}`;
          shaBtn.textContent = `${asset.sha256.slice(0, 12)}… Copy`;
          shaBtn.addEventListener("click", () => copyText(asset.sha256, `Copied SHA-256 for ${asset.name}`));
          tdSha.appendChild(shaBtn);
        } else {
          tdSha.textContent = "—";
          tdSha.style.color = "var(--faint)";
        }

        const tdAction = document.createElement("td");
        const dl = document.createElement("a");
        dl.className = "dl-link press";
        dl.href = asset.browser_download_url;
        dl.textContent = "Download";
        tdAction.appendChild(dl);

        tr.append(tdName, tdPlat, tdSize, tdCount, tdSha, tdAction);
        tbody.appendChild(tr);
      }
    }

    if (selected) {
      document.getElementById("changelogTitle").textContent = selected.name || `Krypton Player ${selected.tag_name}`;
      document.getElementById("changelogDate").textContent = `Published ${formatDate(selected.published_at)} • ${sumDownloads(selected).toLocaleString()} build downloads`;
      document.getElementById("githubReleaseLink").href =
        selected.html_url || `https://github.com/${REPO_SLUG}/releases/tag/${encodeURIComponent(selected.tag_name)}`;
      renderReleaseMarkdown(document.getElementById("changelogBody"), selected.body);
    }
  }

  function normalizeLiveRelease(rel) {
    const rawAssets = rel.assets || [];
    const assets = rawAssets
      .filter((a) => isInstallableAsset(a.name))
      .map((a) => {
        const rawDigest = String(a.digest || "");
        const sha = rawDigest.toLowerCase().startsWith("sha256:") ? rawDigest.slice(7).toLowerCase() : "";
        return {
          name: a.name,
          size: a.size,
          download_count: a.download_count || 0,
          browser_download_url: a.browser_download_url,
          platform: classifyAssetPlatform(a.name),
          sha256: sha,
        };
      });
    return {
      tag_name: rel.tag_name,
      name: rel.name || rel.tag_name,
      published_at: rel.published_at,
      prerelease: Boolean(rel.prerelease),
      html_url: rel.html_url,
      body: rel.body || "",
      assets,
    };
  }

  async function loadSnapshotFirst() {
    try {
      const resp = await fetch("./releases-snapshot.json", { cache: "no-store" });
      if (!resp.ok) return false;
      const snap = await resp.json();
      if (snap && Array.isArray(snap.releases) && snap.releases.length) {
        state.stats = snap.stats || state.stats;
        state.releases = snap.releases;
        if (!state.selectedTag) state.selectedTag = snap.stats?.latest_tag || snap.releases[0].tag_name;
        renderAll();
        document.getElementById("syncStatus").textContent = "Snapshot loaded • Checking GitHub API...";
        return true;
      }
    } catch {
      // Ignore offline snapshot error
    }
    return false;
  }

  async function syncGitHubApi(force) {
    const statusEl = document.getElementById("syncStatus");
    if (!force) {
      try {
        const cachedRaw = localStorage.getItem(CACHE_KEY);
        if (cachedRaw) {
          const cached = JSON.parse(cachedRaw);
          if (Date.now() - (cached.ts || 0) < CACHE_TTL_MS && Array.isArray(cached.releases) && cached.releases.length) {
            state.stats = cached.stats || state.stats;
            state.releases = cached.releases;
            if (!state.selectedTag) state.selectedTag = cached.stats?.latest_tag || cached.releases[0].tag_name;
            renderAll();
            statusEl.textContent = "Synced via cache (<15m)";
            return;
          }
        }
      } catch {
        // Ignore cache error
      }
    }

    try {
      statusEl.textContent = "Syncing GitHub Releases API...";
      const headers = { Accept: "application/vnd.github+json" };
      const [repoResp, relResp] = await Promise.all([
        fetch(`https://api.github.com/repos/${REPO_SLUG}`, { headers }),
        fetch(`https://api.github.com/repos/${REPO_SLUG}/releases?per_page=8`, { headers }),
      ]);
      if (!repoResp.ok || !relResp.ok) {
        statusEl.textContent = `Snapshot mode (GitHub API ${relResp.status})`;
        return;
      }
      const repoJson = await repoResp.json();
      const relJson = await relResp.json();
      const published = (relJson || []).filter((r) => !r.draft);
      if (!published.length) return;

      let totalDl = 0;
      for (const r of published) {
        for (const a of r.assets || []) totalDl += Number(a.download_count || 0);
      }

      const oldShaMap = new Map();
      for (const r of state.releases) {
        for (const a of r.assets || []) {
          if (a.sha256) oldShaMap.set(`${r.tag_name}:${a.name}`, a.sha256);
        }
      }

      const liveReleases = published.map((r) => {
        const norm = normalizeLiveRelease(r);
        for (const a of norm.assets) {
          if (!a.sha256) a.sha256 = oldShaMap.get(`${norm.tag_name}:${a.name}`) || "";
        }
        return norm;
      });
      const latest = liveReleases.find((r) => !r.prerelease) || liveReleases[0];
      const nextStats = {
        stars: repoJson.stargazers_count || state.stats.stars,
        forks: repoJson.forks_count || state.stats.forks,
        watchers: repoJson.subscribers_count || state.stats.watchers,
        total_downloads: totalDl,
        latest_tag: latest.tag_name,
      };

      state.stats = nextStats;
      state.releases = liveReleases;
      if (!state.selectedTag || !liveReleases.some((r) => r.tag_name === state.selectedTag)) {
        state.selectedTag = latest.tag_name;
      }
      renderAll();
      statusEl.textContent = `Live GitHub API • ${latest.tag_name}`;

      try {
        localStorage.setItem(CACHE_KEY, JSON.stringify({ ts: Date.now(), stats: nextStats, releases: liveReleases }));
      } catch {
        // Quota full
      }
    } catch {
      statusEl.textContent = state.releases.length ? "Offline snapshot mode" : "Unable to reach GitHub API";
    }
  }

  function setTourIndex(idx) {
    const cleanIdx = ((idx % TOUR_SLIDES.length) + TOUR_SLIDES.length) % TOUR_SLIDES.length;
    state.tourIdx = cleanIdx;
    const slide = TOUR_SLIDES[cleanIdx];

    document.getElementById("tourPhoneImg").src = slide.img;
    document.getElementById("tourMiniArt").src = slide.img;
    document.getElementById("tourMiniTitle").textContent = slide.miniTitle;
    document.getElementById("tourMiniSub").textContent = slide.miniSub;
    document.getElementById("tourDescTitle").textContent = slide.descTitle;
    document.getElementById("tourDescText").textContent = slide.descText;
    document.getElementById("tourProgress").style.width = slide.progress;
    document.getElementById("tourNavHl").style.transform = `translateX(${cleanIdx * 100}%)`;

    document.querySelectorAll(".tour-tab").forEach((btn, i) => {
      btn.classList.toggle("active", i === cleanIdx);
    });
  }

  function initTour() {
    document.querySelectorAll(".tour-tab").forEach((btn) => {
      btn.addEventListener("click", () => {
        setTourIndex(Number(btn.getAttribute("data-tour-idx") || 0));
      });
    });

    document.getElementById("tourNextBtn").addEventListener("click", () => setTourIndex(state.tourIdx + 1));
    const playBtn = document.getElementById("tourPlayBtn");
    const restartAuto = () => {
      clearInterval(state.tourAuto);
      if (state.tourPlaying) {
        state.tourAuto = setInterval(() => setTourIndex(state.tourIdx + 1), 4200);
      }
    };
    playBtn.addEventListener("click", () => {
      state.tourPlaying = !state.tourPlaying;
      playBtn.textContent = state.tourPlaying ? "⏸" : "▶";
      restartAuto();
    });

    document.getElementById("tourPhoneBox").addEventListener("click", () => {
      const s = TOUR_SLIDES[state.tourIdx];
      openLightbox(s.img, s.descTitle);
    });

    setTourIndex(0);
    restartAuto();
  }

  function initFaqAndScrollers() {
    document.querySelectorAll(".faq-q").forEach((btn) => {
      btn.addEventListener("click", () => {
        const item = btn.closest(".faq-item");
        const isOpen = item.classList.contains("open");
        document.querySelectorAll(".faq-item").forEach((el) => {
          el.classList.remove("open");
          el.querySelector(".faq-q").setAttribute("aria-expanded", "false");
        });
        if (!isOpen) {
          item.classList.add("open");
          btn.setAttribute("aria-expanded", "true");
        }
      });
    });

    document.querySelectorAll("[data-scroll-target]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = document.getElementById(btn.getAttribute("data-scroll-target"));
        const dir = Number(btn.getAttribute("data-dir") || 1);
        if (target) target.scrollBy({ left: dir * 360, behavior: "smooth" });
      });
    });

    // Navbar scroll solidify + mobile menu + off-screen animation pause
    const topnav = document.getElementById("topnav");
    const onScroll = () => topnav.classList.toggle("solid", window.scrollY > 24);
    window.addEventListener("scroll", onScroll, { passive: true });
    onScroll();

    const menuBtn = document.getElementById("menuBtn");
    const drawer = document.getElementById("mobileDrawer");
    menuBtn.addEventListener("click", () => drawer.classList.toggle("open"));
    drawer.querySelectorAll("a").forEach((a) => a.addEventListener("click", () => drawer.classList.remove("open")));

    if ("IntersectionObserver" in window) {
      const obs = new IntersectionObserver((entries) => {
        for (const e of entries) {
          e.target.classList.toggle("paused", !e.isIntersecting);
        }
      });
      document.querySelectorAll("section").forEach((sec) => obs.observe(sec));
    }
  }

  function openLightbox(src, title) {
    document.getElementById("lightboxImg").src = src;
    document.getElementById("lightboxTitle").textContent = title || "Screen Preview";
    document.getElementById("lightboxModal").classList.add("open");
  }

  function initModalsAndDownloads() {
    const qrModal = document.getElementById("qrModal");
    const openQr = () => {
      const shareUrl = window.location.href.split("#")[0];
      document.getElementById("shareUrlLabel").textContent = shareUrl;
      if (window.KryptonQR && typeof window.KryptonQR.renderToCanvas === "function") {
        window.KryptonQR.renderToCanvas(document.getElementById("qrCanvas"), shareUrl, { size: 220, margin: 3 });
      }
      qrModal.classList.add("open");
    };

    document.getElementById("openQrBtn").addEventListener("click", openQr);
    document.getElementById("communityShareBtn").addEventListener("click", openQr);
    document.getElementById("footerShareBtn").addEventListener("click", openQr);
    document.getElementById("closeQrBtn").addEventListener("click", () => qrModal.classList.remove("open"));
    qrModal.addEventListener("click", (e) => {
      if (e.target === qrModal) qrModal.classList.remove("open");
    });

    document.getElementById("copyPageUrlBtn").addEventListener("click", () => {
      copyText(window.location.href.split("#")[0], "Krypton Player link copied!");
    });

    const lightbox = document.getElementById("lightboxModal");
    document.querySelectorAll("[data-shot]").forEach((btn) => {
      btn.addEventListener("click", () => openLightbox(btn.getAttribute("data-shot"), btn.getAttribute("data-title")));
    });
    document.getElementById("closeLightboxBtn").addEventListener("click", () => lightbox.classList.remove("open"));
    lightbox.addEventListener("click", (e) => {
      if (e.target === lightbox) lightbox.classList.remove("open");
    });

    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        qrModal.classList.remove("open");
        lightbox.classList.remove("open");
      }
    });

    document.querySelectorAll(".tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        document.querySelectorAll(".tab-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
        state.platformFilter = btn.getAttribute("data-platform") || "all";
        renderAll();
      });
    });

    document.getElementById("versionSelect").addEventListener("change", (e) => {
      state.selectedTag = e.target.value;
      renderAll();
    });

    document.getElementById("refreshApiBtn").addEventListener("click", () => syncGitHubApi(true));
  }

  document.addEventListener("DOMContentLoaded", async () => {
    initTour();
    initFaqAndScrollers();
    initModalsAndDownloads();
    await loadSnapshotFirst();
    syncGitHubApi(false);
  });
})();
