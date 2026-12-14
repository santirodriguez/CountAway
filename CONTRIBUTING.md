<p align="center">
  <img src="docs/assets/branding/countaway.png" alt="CountAway app icon" width="100" />
</p>

<h1 align="center">Contribute to CountAway</h1>

Found a bug, a translation that sounds a little off, or a way to make CountAway easier to use? [Open an issue](https://github.com/santirodriguez/CountAway/issues/new). For bugs, include your Android version, what you tried, and what happened. Please remove personal details from screenshots and examples.

## Open a pull request

Please start from the **active `release/X.Y.Z` branch** and select that same branch as the **base** of your pull request. You can find it in [Branches](https://github.com/santirodriguez/CountAway/branches). If there’s no active release branch or you’re unsure which one to use, ask in an issue and I’ll point you in the right direction.

Keep each PR focused. Tell me what changed and how you checked it. For larger changes, let’s discuss the idea first. The [build instructions](README.md#build) are there if you need them.

## Translate CountAway

You can help with translations using just a text editor.

1. For wording fixes, edit the relevant resources in the existing language folder. For a new language, use all the XML files in [values](app/src/main/res/values/) as your reference and create a folder such as `values-fr` alongside it.
2. Translate all translatable strings, plurals and string arrays. Keep resource names, markup, placeholders such as `%1$s`, and array order and length intact. Include the plural form `other`. Skip styles, colors and resources marked `translatable="false"`.
3. For a new language, use **CountAway** as the working name. Suggestions are welcome, especially with a note about their meaning. I’ll choose the final localized name and handle branding, language selection and packaging. Keep existing localized names when editing a translation.
4. Have a fluent speaker review the wording. If you have Python 3, check the translation from the repository root, replacing `values-fr` with your folder.

```bash
python3 scripts/verify-localizations.py --resource-dir values-fr
```

Include the language’s native name, the resource folder and any wording or plural choices worth discussing. If you couldn’t run the check, just mention it in the PR.

Thanks for helping make CountAway feel at home in more languages.
