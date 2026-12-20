# Material Color Utilities

Salt uses the Kotlin sources from [Google Material Color Utilities](https://github.com/material-foundation/material-color-utilities/tree/e7dd2e6b54aa20d9a820aa11598a020e04ff9aa1/kotlin), licensed under Apache 2.0. This is the unmodified subset for HCT, dynamic color and the ten Material schemes. Keeping the source here pins the 2026 CMF implementation and allows offline builds.

To update, copy the same paths from upstream and its Kotlin license. Run SeedSchemeTest and HomeLayoutUiTest to check contrast and the style picker. The Salt adapter lives in ui/theme/MaterialPalettes.kt.
