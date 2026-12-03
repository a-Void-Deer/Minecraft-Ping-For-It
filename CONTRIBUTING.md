# Contributing to Ping For It

Thank you for your interest in contributing to **Ping For It**!  

To ensure a smooth process, please follow these guidelines.

---

## 🌳 Branches and Versions

### **Default Branch (1.21.1)**
- This is the **primary development branch** and the only one where new features / fixes are built.
- All pull requests (PRs) target this branch unless explicitly stated otherwise.

### **Version Branches**
- PRs for porting / migrating mod to other versions are allowed.
  - Recommand start porting based on a specific version tag of 1.21.1 branch.
  - Porting should be done under the constraints of the documentation, unless the implementation of a certain version of the game makes the documentation constraints difficult to implement.

---

## 🤖 AI rules and helps

### About PR

We're happy with how AI encourages more people to contribute to the modding community.
However, to reduce the pressure on developers and avoid overly low-quality PRs, we have the following rules:

- No **purely** AI PRs. That means, you should at least:
  - Understand architecture related to your changes.
  - Reviewed your PR.
  - Know what you changed, and what these changes mean.
  - **(MUST)** PR messages should not be fully written by AI. (Translations are OK)
  - **(MUST)** Be honest about AI usage. If you use AI in your PR, briefly describe where and how in the PR details.

PRs that violate the rules above may be **directly closed**. Violating rules with a `(MUST)` may lead to **being blocked** from opening more PRs.

### About documentation

We've put an `AGENTS.md` in documentation folder, and included structions to help user understand the mod's code or help user changing the documentation.

---

## ☕ Java Style

- Annotate every class declared in a newly added source file with JetBrains `@NotNullByDefault`.
- Annotate any type, field, parameter, return value, local variable, or generic type argument that may be `null` with `@Nullable`. Do not leave nullability implicit in code you touch.
- Annotate immutable arrays and collections with `@Unmodifiable` or `@UnmodifiableView`, as appropriate. For arrays, use type-use syntax such as `String @Unmodifiable []`.

---

## 📝 Documentation

- Before editing anything under `docs/`, read the [documentation guide](https://github.com/a-Void-Deer/Minecraft-Ping-For-It/blob/1.21.1/docs/README.md) and use it to find the page that owns the fact you are changing. It explains document authority and routes each kind of change to the owning pages.

---

## 🚀 Pull Requests
- PRs, if merged, are **usually squashed** into a single commit.

---

Thanks for contributing! ✨

> This contribution guide is rewritten based on [LukenSkyne's contributing guideline](https://github.com/LukenSkyne/Minecraft-Ping-Wheel/blob/1.18.2/CONTRIBUTING.md).