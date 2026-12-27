# Make a theme

A theme changes the colors, corners, spacing, sizes, font and wallpaper of Mystify, and where some of
its parts are. You can make one in Settings without any code, or write the file yourself.

## Pick a ready-made theme

**Settings → Appearance** starts with three choices: Liquid Glass, Mystify and **Themes**. The last
one opens the gallery. A theme from there sets the whole look, including the layout it is made for.

To use one as a starting point, pick it and choose **Change a copy**. You get a theme of your own that
starts with everything the original has.

## In Settings

1. Open **Settings → Appearance** and choose **New theme**. It starts with the look you have now.
2. Give it a name, and pick the layout it is for.
3. Open **Colors**, **Shapes and sizes** and **Arrangement** and change what you like. The app follows right away.
4. For another font, type its name under **Font**. It has to be installed on your computer.

Mystify saves as you go. Your theme comes first in the gallery, so you can switch at any time.

**Remove theme** takes it off the list. Its file stays in the themes folder with `.bak` at the end.
Take that ending away to get the theme back.

## Share a theme

The quick way is **Copy theme** below your theme. Paste it into a chat or a post. Whoever wants it copies
that text and presses **Ctrl+V** in Mystify.

A wallpaper doesn't fit into text, so send the files of a theme that has one:

1. Choose **Themes folder** in **Settings → Appearance**.
2. Send the `.css` file of your theme and the picture.

To use a theme somebody sent you, drop the `.css` file on the Mystify window, or choose
**Add theme…**. Keep its wallpaper in the same folder when you do, and Mystify takes both.

A theme can't run anything or reach the internet. It only changes how the app looks.

To have everybody find your theme in the gallery, see [Add a theme to the gallery](#add-a-theme-to-the-gallery).

## Write the file yourself

Every `.css` file in the themes folder is a theme. Choose **Open file** below your theme to edit it.
Mystify shows your changes about a second after you save.

```css
/*
 * @name Neon night
 * @author You
 * @layout spotify
 * @about City lights after dark.
 */

:root {
  --bg-top: #1b1140;
  --bg-bottom: #07050f;
  --panel: #120c26;
  --raised: #1f163d;
  --hover: #2e2158;
  --text: #f4efff;
  --muted: #b9add9;
  --accent: #3df5c4;

  --button-radius: 6px;
  --cover-radius: 2px;

  --font: "Segoe UI";
  --wallpaper: url("city.jpg");
  --wallpaper-dim: 40%;
}
```

You can leave out anything. Buttons and the play button take their colors from the main ones unless
you set them. A complete example to start from:
[neon-night.css](https://github.com/Angelydapeely56/Mystify/blob/main/docs/examples/neon-night.css).

The lines at the top are optional:

| Line | What it does |
| --- | --- |
| `@name` | The name in Settings. Without it, the name of the file |
| `@author` | Who made it |
| `@layout` | `glass` or `spotify`. Switches to that layout when the theme is chosen |
| `@about` | What it is like, in a short sentence. The gallery shows it |

## Variables

### Colors

| Variable | Colors |
| --- | --- |
| `--bg-top`, `--bg-bottom` | The background, from top to bottom |
| `--bg-glow` | The glow in the background |
| `--accent` | Highlights and active controls |
| `--text`, `--muted`, `--faint` | Text, from strongest to weakest |
| `--ink` | Text and icons on top of bright colors |
| `--panel`, `--raised`, `--hover` | Panels, the cards on them, and cards under the pointer |
| `--panel-border` | A line around the panels of the Mystify layout. Without it there is none |
| `--popup` | Menus and dialogs |
| `--button-bg`, `--button-hover-bg`, `--button-color`, `--button-border` | Buttons |
| `--button-active-bg`, `--button-active-color` | Selected buttons |
| `--play-bg`, `--play-color` | The play button |
| `--icon-color`, `--icon-hover-bg` | Buttons that are only an icon |
| `--surface-bg`, `--surface-border` | Cards and settings |

Colors can be `#rrggbb`, `#rrggbbaa`, `rgb()`, `rgba()`, `hsl()` or `hsla()`. `var(--name)` works too.

Liquid Glass panels are see-through, so `--panel`, `--raised` and `--hover` show mostly in the
Mystify layout. The playing song tints the glow of the Liquid Glass background. Set `--bg-glow` to
keep one color, or `transparent` for no glow.

### Shapes and sizes

| Variable | Sets | From | To |
| --- | --- | --- | --- |
| `--panel-radius` | Corners of panels | `0px` | `40px` |
| `--card-radius` | Corners of cards and settings | `0px` | `30px` |
| `--button-radius` | Corners of buttons | `0px` | `30px` |
| `--cover-radius` | Corners of covers. Small covers get less | `0px` | `40px` |
| `--gap` | Space between panels | `4px` | `28px` |
| `--row-height` | Height of a song in a list | `38px` | `64px` |
| `--cover-size` | Width of covers on Home and in shelves | `120px` | `260px` |

Values outside these limits are set to the nearest one, so pages always have room.

### Arrangement

These change where things are and how they are drawn. The first value is the usual one.

| Variable | Values | What it does |
| --- | --- | --- |
| `--player` | `bottom`, `top` | Where the player is. `top` puts it below the search |
| `--player-frame` | `off`, `on` | A panel of its own around the player |
| `--panel-titles` | `off`, `on` | The name of each panel on its upper edge, as in a terminal |
| `--lists` | `plain`, `lines`, `stripes` | Lines between songs, or every second one shaded |
| `--title-case` | `normal`, `upper`, `lower` | The letters of page and section titles |
| `--player-cover` | `square`, `record` | `record` turns the cover in the player into a record that spins while it plays |
| `--page-tint` | `0%` to `100%` | How much of the cover's color shows at the top of a page |

`--player`, `--player-frame`, `--panel-titles` and `--page-tint` belong to the Mystify layout. In
Settings, all but the last are under **Arrangement**.

### Glass

| Variable | Sets |
| --- | --- |
| `--blur` | How blurred the glass is, such as `28px` |
| `--glass-opacity`, `--button-opacity`, `--surface-opacity` | How solid something is, from `0` to `1` |

### Font and wallpaper

| Variable | Sets |
| --- | --- |
| `--font` | The font, by the name it has in your system |
| `--title-font` | Another font for big titles. Without it they use `--font` |
| `--wallpaper` | A `png`, `jpg` or `webp` picture in the themes folder, up to 16 MB |
| `--wallpaper-dim` | How much the picture is darkened. `45%` unless you set it |

These four work only in theme files. A **Custom background** chosen in Settings goes over the
wallpaper of the theme.

## What a theme can't change

Mystify is not a web page, so other CSS has no effect. Apart from what is under
[Arrangement](#arrangement), a theme can't move buttons, hide parts of the app or add new ones. Some of that is in Settings:

- **Settings → Appearance** has the layout, the zoom, the columns of song lists and a library that
  shows only covers.
- Drag the edge of the library or the right panel to make it wider.
- The sections on Home can be moved and hidden.

New buttons are possible with an
[extension](https://github.com/Angelydapeely56/Mystify/blob/main/docs/extensions.md).

## Change every theme at once

**Custom CSS (hot-reload)** in **Settings → Appearance** opens `custom.css`. What you set there goes on
top of whichever theme you choose. It takes the same variables, except the font and wallpaper ones.

## Colors that change by themselves

An extension can set the same variables while the app runs, for example to match the cover:

```js
Mystify.theme.set({ accent: "#5cc8ff", buttonRadius: "6px" });
Mystify.theme.reset();
```

This goes on top of the theme and `custom.css`. The font and wallpaper can't be set this way.

## Add a theme to the gallery

The themes of the gallery are the `.css` files in the
[`themes`](https://github.com/Angelydapeely56/Mystify/tree/main/themes) folder of the repository.
Yours can be the next one:

1. Fill in `@name`, `@author`, `@layout` and `@about`.
2. Set at least `--bg-top`, `--bg-bottom`, `--panel`, `--raised`, `--hover`, `--text`, `--muted` and
   `--accent`. Leave out `--wallpaper`, because pictures don't come with the app.
3. Put the file in `themes` and add its name to `FILES` in
   [`gallery.rs`](https://github.com/Angelydapeely56/Mystify/blob/main/crates/mystify/src/themes/gallery.rs).
4. Run `cargo test -p mystify gallery`. It tells you when a text would be hard to read on its background.
5. Open a pull request with a screenshot.

If you don't use Git, [suggest your theme](https://github.com/Angelydapeely56/Mystify#suggest-a-feature)
with the file and a screenshot, and somebody can add it for you.

The color sets below **Colors** are one line each in
[`themes.rs`](https://github.com/Angelydapeely56/Mystify/blob/main/crates/mystify/src/themes.rs).
