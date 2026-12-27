//! The third choice in Settings: whole themes.
use super::*;

async fn appearance(w: &mut Walk) {
    w.go(Route::Settings).await;
    w.click("Appearance");
    w.wait().await;
}

fn chosen(w: &mut Walk) -> (String, Option<Skin>) {
    let extra = &w.desk().extra;
    (extra.theme.clone(), extra.skin)
}

#[tokio::test(flavor = "multi_thread")]
#[ignore = "needs MYSTIFY_FIXTURE and a GPU"]
async fn a_theme_is_picked_and_copied() {
    let mut w = Walk::playing(NORMAL).await;
    w.app.0.set_skin(&mut w.host.ctx, Skin::Glass);
    let usual = w.desk().look;
    appearance(&mut w).await;
    w.save("0-choices");
    w.click("Themes");
    w.wait().await;
    w.scroll_to("Terminal", 300.).await;
    w.save("1-gallery");
    w.click("Terminal");
    w.wait().await;
    assert_eq!(chosen(&mut w), ("gallery:terminal".to_owned(), Some(Skin::Spotify)));
    assert_eq!((w.desk().look.row, w.desk().look.gap), (38., 8.));
    w.save("2-terminal");
    w.scroll_to("Change a copy", 400.).await;
    w.save("3-copy");
    w.click("Change a copy");
    w.wait().await;
    let id = w.desk().extra.theme.clone();
    let source = std::fs::read_to_string(themes::folder().join(id.strip_prefix("file:").expect("a file"))).unwrap();
    assert!(source.contains("@name My Terminal") && source.contains("--accent: #39ff6a") && !source.contains("@author Mystify"), "{source}");
    w.scroll_to("Theme name", 60.).await;
    w.save("4-editor");
    // From one listener to another, as text.
    w.scroll_to("Copy theme", 400.).await;
    w.click("Copy theme");
    w.wait().await;
    w.save("4-shared");
    w.at(Vec2::ZERO);
    w.events(&[E::Paste(format!("```css\n{}\n```", source.replace("My Terminal", "Sent")))]);
    w.wait().await;
    assert_eq!((w.desk().theme_name().as_str(), w.desk().themes.own("file:my-theme-2.css").is_some()), ("Sent", true));
    // Back to a layout without any theme.
    w.app.0.set_theme(&mut w.host.ctx, "gallery:vinyl");
    w.wait().await;
    w.scroll_to("Liquid Glass", 300.).await;
    w.click("Liquid Glass");
    w.wait().await;
    assert_eq!(chosen(&mut w), (String::new(), Some(Skin::Glass)));
    assert_eq!(w.desk().look, usual);
    w.save("5-back");
}

#[tokio::test(flavor = "multi_thread")]
#[ignore = "needs MYSTIFY_FIXTURE and a GPU"]
async fn every_theme_of_the_gallery() {
    let mut w = Walk::playing(NORMAL).await;
    for theme in themes::shipped() {
        w.app.0.set_theme(&mut w.host.ctx, &theme.id);
        for (name, page) in [("home", Route::home()), ("playlist", list("m_road"))] {
            w.go(page).await;
            w.save(&format!("{}-{name}", theme.name));
        }
    }
}
