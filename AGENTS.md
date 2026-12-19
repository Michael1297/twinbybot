# Rules for Claude in this repository

This file is written in English only; any addition to it must be in English as well.

## Project Context

Before making significant changes:
- Read docs/ai-context/PROJECT_MAP.md
- Consult relevant architecture documentation.
- Trace dependencies before modifying shared modules.
- Keep documentation synchronized with significant architectural changes.

## No unit tests

Do not write unit tests: new ones are not needed. Check changes by building and by running the server against
sample requests instead. Existing tests are only kept compiling when a change breaks their build.

## Prefer ready-made library methods on the server

In the server (`src/`), when a library available from Maven already has a method for the job (Spring, Apache Commons,
Jackson, Guava, Lombok and the like), use it instead of writing your own helper. Boilerplate (getters, setters,
constructors that only assign fields, loggers) is generated with Lombok rather than written by hand. Add the dependency to `pom.xml` if needed.
Own code is for logic that is specific to this project.

## Sort strings in natural order

Strings that may contain numbers (file names, names, versions, ids) are sorted with
[java-nat-sort](https://github.com/gpanther/java-nat-sort) (`net.grey-panther:natural-comparator`, already in
`pom.xml`): `CaseInsensitiveSimpleNaturalComparator.getInstance()`, or `SimpleNaturalComparator.getInstance()` where
case must matter, so `item2` comes before `item10`. Paths are sorted by file name with
`util.FileNaturalComparator.INSTANCE` (built on the case-insensitive one), not `Comparator.comparing(Path::getFileName)`.

## No needless explicit type arguments

Do not write explicit type arguments (`Foo.<String>getInstance()`, `new ArrayList<String>()`) when the code compiles
without them: Java infers them. Add one only where inference fails or picks the wrong type.

## Compare the app's keys ignoring case

Keys that come from Twinby's screen (Flutter semantics identifiers such as `profileFeed-ProfileCard` or
`profileFeed-Button-Compatibility`, resource ids, class names and other fixed labels the app reports) are compared
with `equalsIgnoreCase`, not `equals`: the app may change their case between versions. Where such a key must be
compared with `equals` after all, put a one-line comment next to it with the reason.

## Case-insensitive maps and sets for user input (recommended)

A recommendation, not a requirement. For a `Map` with `String` keys that is looked up with a value a person may type
(an environment variable, a setting in `application.yml`, a request parameter), prefer Spring's
`LinkedCaseInsensitiveMap` over `Map.of` / `HashMap`, so `Anthropic` finds `anthropic`. For a `Set<String>` of the
same kind, prefer `Collections.newSetFromMap(new LinkedCaseInsensitiveMap<>())`. A constant one is best filled in an
anonymous initializer block (`new LinkedCaseInsensitiveMap<>() {{ put(...); }}`); where that is not possible, in a
`static` (or instance) initializer block.

## Commit at the end of every task

When a task that changed files is finished, always commit without asking:

- The message is in English and meaningful: the first line says what changed (up to ~72 characters), then a blank
  line and a short note on why and how.
- Independent changes go into separate commits.
- A small follow-up to the previous commit (same purpose, e.g. another fix in the same file) is folded into it
  with `git commit --amend` instead of a new commit, but only while that commit is not pushed yet
  (check with `git status` / `git log @{u}..`). Rewrite the amended message so it describes the combined change.
- Commit only the task's files: never add `android/.idea/`, local `application.yml` files with keys, `*.db`
  databases, screen dumps or `hs_err_pid*.log`.
- Work on the current branch (`master`); do not create a new one.
- Do not push: `git push` only when asked.
- If the build fails, fix it first and then commit; if it cannot be fixed, do not commit and say so.
- If a commit cannot be created, explain why and end the final chat reply with the complete proposed commit
  message in a copyable code block. Use a separate block for each pending commit.
