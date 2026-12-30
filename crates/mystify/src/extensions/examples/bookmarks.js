// @name Bookmarks
// @description Bookmark moments or A-B sections of any song, jump back, or loop a section.
// @about Save single timestamps or named start-to-end sections per track so you can jump straight to a favorite drop, solo, bridge, or chorus—and optionally loop that section while practicing or listening.
// @about Shift+B saves a quick moment (Shift+G jumps to it). Shift+I marks section start, Shift+O saves section end, and Shift+L toggles looping the active section. Click "Bookmarks & sections" in the player menu to pick, loop, or delete saved sections.
// @icon Pin
// @category Playback, Shortcuts
// @example Quick bookmark: Press Shift+B to save the current moment and Shift+G to jump back.
// @example Song sections: Press Shift+I at the start of a section and Shift+O at the end to save a section, then press Shift+L to loop it or open the Sections modal from the player bar.
// @version 2.0
// @author Mystify

(function Bookmarks() {
    const { Player, LocalStorage, Playbar, Keyboard, PopupModal, showNotification } = Spicetify;
    const key = () => Player.data?.item.uri;
    const sectionKey = (uri) => `sections:${uri}`;

    let markStartMs = null;
    let loopingIndex = -1;
    let lastUri = null;

    const goTo = new Playbar.Button("Go to bookmark", "Clock", jump, true);
    new Playbar.Button("Bookmark this moment", "Pin", save);
    const sectionsBtn = new Playbar.Button("Song sections", "Layers", openSectionsModal);

    Keyboard.registerShortcut("shift+b", save);
    Keyboard.registerShortcut("shift+g", jump);
    Keyboard.registerShortcut("shift+i", markStart);
    Keyboard.registerShortcut("shift+o", saveSectionEnd);
    Keyboard.registerShortcut("shift+l", toggleLoop);

    Player.addEventListener("songchange", onTrackChange);
    Player.addEventListener("onprogress", onProgress);
    refresh();

    function loadSections(uri) {
        if (!uri) return [];
        try {
            const raw = LocalStorage.get(sectionKey(uri));
            const parsed = raw ? JSON.parse(raw) : [];
            return Array.isArray(parsed)
                ? parsed.filter((s) => s && typeof s.start === "number" && typeof s.end === "number" && s.end > s.start)
                : [];
        } catch {
            return [];
        }
    }

    function saveSections(uri, list) {
        if (!uri) return;
        LocalStorage.set(sectionKey(uri), JSON.stringify(list));
    }

    function onTrackChange() {
        const uri = key();
        if (uri !== lastUri) {
            lastUri = uri;
            markStartMs = null;
            loopingIndex = -1;
        }
        refresh();
    }

    function refresh() {
        const uri = key();
        const at = uri && LocalStorage.get(uri);
        goTo.disabled = !at;
        goTo.label = at ? `Go to bookmark at ${Player.formatTime(Number(at))}` : "Go to bookmark";
        const sections = loadSections(uri);
        if (loopingIndex >= 0 && sections[loopingIndex]) {
            const sec = sections[loopingIndex];
            sectionsBtn.label = `Looping ${sec.name} (${Player.formatTime(sec.start)}–${Player.formatTime(sec.end)})`;
        } else if (sections.length > 0) {
            sectionsBtn.label = `Song sections (${sections.length})`;
        } else {
            sectionsBtn.label = "Song sections";
        }
    }

    function save() {
        const uri = key();
        if (!uri) return;
        const at = Math.max(1, Math.round(Player.getProgress()));
        LocalStorage.set(uri, at);
        showNotification(`Bookmarked at ${Player.formatTime(at)}`);
        refresh();
    }

    function jump() {
        const uri = key();
        const at = Number(uri && LocalStorage.get(uri));
        if (at) Player.seek(Math.max(2, at));
    }

    function markStart() {
        const uri = key();
        if (!uri) return;
        markStartMs = Math.max(0, Math.round(Player.getProgress()));
        showNotification(`Section start marked at ${Player.formatTime(markStartMs)} (press Shift+O at end)`);
    }

    function saveSectionEnd() {
        const uri = key();
        if (!uri) return;
        const now = Math.max(1, Math.round(Player.getProgress()));
        if (markStartMs === null) {
            markStartMs = now;
            showNotification(`Section start marked at ${Player.formatTime(now)} (press Shift+O again at end)`);
            return;
        }
        const start = Math.min(markStartMs, now);
        const end = Math.max(markStartMs, now);
        if (end - start < 500) {
            showNotification("Section must be at least half a second long", true);
            return;
        }
        const list = loadSections(uri);
        const name = `Section ${list.length + 1}`;
        list.push({ name, start, end });
        saveSections(uri, list);
        markStartMs = null;
        showNotification(`Saved ${name} (${Player.formatTime(start)}–${Player.formatTime(end)})`);
        refresh();
    }

    function toggleLoop() {
        const uri = key();
        const list = loadSections(uri);
        if (list.length === 0) {
            showNotification("No saved sections for this track yet (Shift+I then Shift+O)", true);
            return;
        }
        if (loopingIndex >= 0) {
            loopingIndex = -1;
            showNotification("Section loop off");
        } else {
            loopingIndex = 0;
            const sec = list[0];
            Player.seek(Math.max(2, sec.start));
            showNotification(`Looping ${sec.name} (${Player.formatTime(sec.start)}–${Player.formatTime(sec.end)})`);
        }
        refresh();
    }

    function onProgress(ms) {
        if (loopingIndex < 0) return;
        const uri = key();
        const list = loadSections(uri);
        const sec = list[loopingIndex];
        if (!sec) {
            loopingIndex = -1;
            refresh();
            return;
        }
        if (typeof ms === "number" && ms >= sec.end) {
            Player.seek(Math.max(2, sec.start));
        }
    }

    function openSectionsModal() {
        const uri = key();
        if (!uri) {
            showNotification("Play a track to manage song sections", true);
            return;
        }
        const list = loadSections(uri);
        const title = Player.data?.item?.name || "Current track";
        const items = list.length
            ? list.map((s, i) => `${i + 1}. ${s.name}: ${Player.formatTime(s.start)} – ${Player.formatTime(s.end)}${loopingIndex === i ? "  [Looping]" : ""}`)
            : ["No sections saved yet. Press Shift+I at the start and Shift+O at the end."];

        const buttons = [];
        list.slice(0, 4).forEach((s, i) => {
            buttons.push({
                id: `play_${i}`,
                label: `Jump: ${s.name}`,
                primary: i === 0,
                onClick: () => {
                    Player.seek(Math.max(2, s.start));
                },
            });
            buttons.push({
                id: `loop_${i}`,
                label: loopingIndex === i ? `Stop loop: ${s.name}` : `Loop: ${s.name}`,
                onClick: () => {
                    if (loopingIndex === i) {
                        loopingIndex = -1;
                        showNotification("Section loop off");
                    } else {
                        loopingIndex = i;
                        Player.seek(Math.max(2, s.start));
                        showNotification(`Looping ${s.name}`);
                    }
                    refresh();
                },
            });
        });
        buttons.push({
            id: "mark_start",
            label: markStartMs === null ? "Mark start here" : `Save end (from ${Player.formatTime(markStartMs)})`,
            onClick: () => {
                if (markStartMs === null) markStart();
                else saveSectionEnd();
            },
        });
        if (list.length > 0) {
            buttons.push({
                id: "clear_all",
                label: "Clear all sections",
                danger: true,
                onClick: () => {
                    loopingIndex = -1;
                    saveSections(uri, []);
                    showNotification("Cleared saved sections for this track");
                    refresh();
                },
            });
        }

        PopupModal.display({
            title: `Song sections · ${title}`,
            text: "Shortcuts: Shift+I marks start, Shift+O saves end, Shift+L toggles loop, Shift+B / Shift+G for quick moment bookmark.",
            sections: [{ heading: "Saved sections", items }],
            buttons,
        });
    }
})();
