# Managed Excludes

![Build](https://github.com/gplassard/managed-excludes/workflows/Build/badge.svg)
[![Version](https://img.shields.io/jetbrains/plugin/v/PLUGIN_ID.svg)](https://plugins.jetbrains.com/plugin/PLUGIN_ID)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/PLUGIN_ID.svg)](https://plugins.jetbrains.com/plugin/PLUGIN_ID)

<!-- Plugin description -->
This plugin makes it possible to manage your project excluded files through configuration files that you can track in version control.

## Managed excludes files

The plugin watches any `.managed-excludes` files and expect the following format
```
apps/go-app/lib
# The file can contain comment
# The paths are relative to the current file's directory 
apps/go-app/app
```
![managed-excludes](./docs/managed-excludes.png)

## Bazel project files

The plugin also provides support for `*.bazelproject` [files](https://ij.bazel.build/docs/project-views.html) and will prompt you to track them in order to track excluded paths from the file
(only explicit exclusions are supported, there is no support for the allow pattern).
![bazelproject](./docs/bazelproject.png)
Detected `WORKSPACE.bazel` or `WORKSPACE` files will also automatically exclude their output directories unless you specifically disable it.

## Git worktrees

When the project is opened from a linked git worktree that has no `.managed-excludes` files of its own, the plugin inherits the excluded folders configured in the IntelliJ project of the main checkout (read from its module files, on project opening and manual refresh only).
A small banner at the top of the file view indicates the number of inherited excluded paths and offers to disable the inheritance for the current worktree, for all the worktrees of the project, or to refresh the exclusion list.

## Debug

You can display the configuration of the plugin by invoking the "Debug managed excludes" intention, or via <kbd>Tools</kbd> > <kbd>Debug Managed Excludes</kbd>.
![debug](./docs/debug-intention.png)

<!-- Plugin description end -->

## Installation
- Through a custom plugin repository (recommended) :
  
  You can use https://raw.githubusercontent.com/gplassard/managed-excludes/main/updatePlugins.xml as a plugin repository
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Manage Plugin Repositories...</kbd>
  ![manage repositories](./docs/manage-repositories.png)
  ![add custom repository](./docs/custom-repository.png)

- Manually:

  Download the [latest release](https://github.com/gplassard/managed-excludes/releases/latest) and install it manually using
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install plugin from disk...</kbd>

---
Plugin based on the [IntelliJ Platform Plugin Template][template].

[template]: https://github.com/JetBrains/intellij-platform-plugin-template
