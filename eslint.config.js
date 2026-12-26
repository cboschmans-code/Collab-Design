import js from "@eslint/js";
import boundaries from "eslint-plugin-boundaries";
import reactHooks from "eslint-plugin-react-hooks";
import globals from "globals";
import tseslint from "typescript-eslint";

export default tseslint.config(
  { ignores: ["**/dist/", "**/build/", "**/generated/", "docs/", ".gradle/"] },
  js.configs.recommended,
  ...tseslint.configs.strict,
  { languageOptions: { globals: globals.node } },
  {
    files: ["web/src/**/*.{ts,tsx}"],
    extends: [reactHooks.configs.flat.recommended],
    plugins: { boundaries },
    languageOptions: { globals: globals.browser },
    settings: {
      "import/resolver": { typescript: { project: "web/tsconfig.json" } },
      "boundaries/elements": [
        { type: "app", pattern: "web/src/app" },
        { type: "shared", pattern: "web/src/shared" },
        { type: "feature", pattern: "web/src/features/*" },
      ],
    },
    rules: {
      // `const { [key]: _, ...others } = map` is how to leave something out of a copy.
      "@typescript-eslint/no-unused-vars": ["error", { ignoreRestSiblings: true }],
      "boundaries/dependencies": [
        "error",
        {
          default: "disallow",
          policies: [
            {
              from: { element: { type: "app" } },
              allow: { to: { element: { types: ["app", "shared"] } } },
            },
            {
              from: { element: { types: ["shared", "feature"] } },
              allow: { to: { element: { type: "shared" } } },
            },
            {
              // Never another feature's internals.
              from: { element: { types: ["app", "feature"] } },
              allow: { to: { element: { type: "feature", fileInternalPath: "index.ts" } } },
            },
          ],
        },
      ],
      "no-restricted-syntax": [
        "error",
        {
          selector: "JSXAttribute[name.name='dangerouslySetInnerHTML']",
          message: "Never render raw HTML.",
        },
      ],
    },
  },
);
