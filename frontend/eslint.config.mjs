import js from "@eslint/js";
import { defineConfig, globalIgnores } from "eslint/config";
import globals from "globals";
import tseslint from "typescript-eslint";

export default defineConfig([
  globalIgnores(["dist/**", "coverage/**"]),
  {
    files: ["**/*.{js,mjs,cjs}"],
    extends: [js.configs.recommended],
  },
  {
    files: ["**/*.{ts,tsx,mts,cts}"],
    extends: [js.configs.recommended, tseslint.configs.recommended],
    rules: { "no-unreachable": "error" },
  },
  {
    files: ["**/*.{js,mjs}"],
    ignores: ["*.config.*", "scripts/**"],
    languageOptions: { globals: globals.browser },
  },
  {
    files: ["*.config.{js,mjs}", "scripts/**/*.{js,mjs}", "**/*.cjs"],
    languageOptions: { globals: globals.node },
  },
]);
