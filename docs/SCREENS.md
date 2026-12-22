# Server-driven screens (experiment)
`GET /v1/screens/:name` returns `{title, root}`, or 204 for "use the native screen". Edit them in the CMS under Screens. `/config` tells each phone which screens to ask for, so the share setting costs no extra requests.

`listing` replaces the profile page. Any other name is a page of its own, opened with a `page` action. Home can hold the same blocks in a `blocks` section.

| Block | Parts |
|---|---|
| column, row | children, pad, gap, bg, border, align, action; row also scroll, wrap. `weight` on any child except `each` shares the row's width |
| text | text, style (hero title price stat strong body small label), color, align, lines |
| image | url, ratio, fit, label |
| button | text, look (main plain quiet), action |
| mark | text, icon, color. A fact with an icon |
| chip | text, action |
| meter | value, max, color |
| divider, space | space has size |
| each | items (a list in the data), limit, children. Use `{{item}}` or `{{item.name}}` inside |
| native | name: gallery stats ownership groups facts awards risk similar. gallery and similar cannot be inside a row |

Every block can have `when` or `unless` with a data path. Data: `games`, `appName` (also in home `blocks`), and on `listing` the whole profile plus `priceLabel` and `priceText`.
Actions: browse, listing, event, events, page, url. A web address always asks the person first and shows the domain.

Safety: the app adds its own risk notice and buy bar to every profile on sale. Sign in, payment and login reveal are always native. Limits are 300 blocks and 12 levels. An unknown block is skipped, and a missing screen falls back to the native one.
