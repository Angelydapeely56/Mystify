// @name Pause After N Tracks
// @description Automatically pauses playback after a configured number of tracks.
// @version 1.0.0
// @author gemoniaa

(() => {
  let tracksPlayed = 0;
  let lastUri = null;

  Mystify.settings.define([
    {
      id: "enabled",
      type: "toggle",
      label: "Enable pause after N tracks",
      default: true,
    },
    {
      id: "limit",
      type: "number",
      label: "Tracks before pausing",
      min: 1,
      max: 100,
      step: 1,
      default: 5,
    },
    {
      id: "status",
      type: "info",
      label: "Status",
      default: "Ready",
    },
    {
      id: "reset",
      type: "button",
      label: "Reset counter",
    },
  ]);

  function updateStatus() {
    const limit = Number(Mystify.settings.get("limit")) || 5;
    Mystify.settings.setInfo("status", `Played ${tracksPlayed} / ${limit} tracks`);
  }

  Mystify.settings.onAction((id) => {
    if (id === "reset") {
      tracksPlayed = 0;
      updateStatus();
      Mystify.showNotification("Track counter reset");
    }
  });

  Mystify.settings.onChange((id) => {
    if (id === "limit" || id === "enabled") {
      updateStatus();
    }
  });

  Mystify.Player.addEventListener("songchange", () => {
    if (!Mystify.settings.get("enabled")) return;

    const uri = Mystify.Player.data?.item?.uri;
    if (!uri || uri === lastUri) return;

    if (lastUri !== null) {
      tracksPlayed += 1;
      const limit = Number(Mystify.settings.get("limit")) || 5;

      if (tracksPlayed >= limit) {
        Mystify.Player.pause();
        Mystify.showNotification(`Paused after ${tracksPlayed} tracks`);
        tracksPlayed = 0;
      }
    }

    lastUri = uri;
    updateStatus();
  });

  updateStatus();
})();
