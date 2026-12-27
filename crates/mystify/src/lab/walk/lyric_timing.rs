//! Lyrics that come too early or too late, for one song.
use super::*;

#[tokio::test(flavor = "multi_thread")]
#[ignore = "needs MYSTIFY_FIXTURE and a GPU"]
async fn one_song_gets_its_own_timing() {
    for (skin, tag) in [(Skin::Spotify, "flat"), (Skin::Glass, "glass")] {
        let mut w = Walk::playing(NORMAL).await;
        w.app.0.set_skin(&mut w.host.ctx, skin);
        let uri = w.desk().audio.now_playing.as_ref().unwrap().uri.clone();
        w.desk().pages.insert(Route::Lyrics(uri.clone()), Arc::new(sung_page()));
        w.desk().extra.lyric_offsets.clear();
        w.desk().extra.offset = 100;
        w.desk().v.pane = Pane::Lyrics;
        w.wait().await;
        w.save(&format!("timing-{tag}-0-closed"));
        w.click("Timing of this song");
        w.wait().await;
        w.save(&format!("timing-{tag}-1-open"));
        for label in ["+1 s", "+1 s", "Advance by 100 ms"] {
            w.click(label);
            w.wait().await;
        }
        assert_eq!((w.desk().lyric_offset(&uri), w.desk().lyric_offset("spotify:track:other")), (2200, 100));
        w.save(&format!("timing-{tag}-2-moved"));
        w.click("Reset");
        w.wait().await;
        assert!(w.desk().extra.lyric_offsets.is_empty());
        w.click("Delay by 100 ms");
        w.wait().await;
        w.click("Close");
        w.wait().await;
        assert_eq!(w.desk().lyric_offset(&uri), 0);
        w.save(&format!("timing-{tag}-3-marked"));
        w.desk().v.expanded = true;
        w.desk().v.stage.mode = 1;
        w.wait().await;
        w.click("Timing of this song");
        w.wait().await;
        w.save(&format!("timing-{tag}-4-stage"));
    }
}
