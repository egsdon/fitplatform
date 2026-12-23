# Legal pages

The server shows these pages, open to anyone, and the app links to them (Settings → Legal):

| File | Address on the server |
|---|---|
| [terms.md](terms.md) | `/legal/terms` |
| [privacy-policy.md](privacy-policy.md) | `/legal/privacy` |
| [community-rules.md](community-rules.md) | `/legal/rules` |
| [delete-account.md](delete-account.md) | `/legal/delete-account`, which Google Play asks for |

They describe what the code does and are not legal advice: have a lawyer look at them before the app goes into a store.

`{{name}}`, `{{contact}}` and `{{country}}` come from the server's settings `LEGAL_NAME`, `LEGAL_CONTACT` and `LEGAL_COUNTRY`. Without them the pages speak of whoever runs the server, which is enough among friends but not for a store.

**Keep them true.** When the code changes what it collects or who receives it, they change with it. When it matters to people, raise `Terms.VERSION` (`shared-contracts`): the app then asks everyone again. The AI coach is switched off and so isn't in them; turning it on means naming the company behind the model first.
