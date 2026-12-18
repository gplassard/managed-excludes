<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# managed-excludes Changelog

## [Unreleased]

### Added

- When the project is opened from a linked git worktree that has no `.managed-excludes` files of its own, the excluded folders recorded in the IntelliJ project state of the main checkout (`.idea/modules.xml` and its module files; the main checkout does not use the plugin) are inherited: a small banner at the top of the file view shows the number of inherited paths and offers to disable the inheritance for the current worktree, for all the worktrees of the project, or to refresh. The exclusions of the main checkout are only checked on project opening and manual refresh

## [0.0.30] - 2026-12-12

### Added

- When the project is opened from a linked git worktree, the configuration about which tracked files are active (tracked `.bazelproject` files, excluded Bazel workspaces) is read from the main checkout; the excluded paths stay contextual to each checkout. The main checkout is the source of truth: tracking changes made from a worktree are reverted the next time the project is opened

### Changed

- Migrate file resolution from `LocalFileSystem` to the Eel API (`VirtualFileManager.findFileByNioPath`) so the plugin works with WSL, Docker, and SSH projects

## [0.0.29] - 2026-11-05

- Bump IDEA version range

## [0.0.28] - 2026-07-26

- Fix bazel exclude path for custom named directories

## [0.0.27] - 2026-07-16

- Bump IDEA version range

## [0.0.26] - 2026-04-19

- Fix RPC service resolution in JetBrains Gateway mode

## [0.0.25] - 2026-04-09

- Make the plugin modular for better support in Jetbrains Gateway

## [0.0.24] - 2026-04-03

- Fix support in Jetbrains Gateway server mode

## [0.0.23] - 2026-03-26

- Bump IDEA version range

## [0.0.22] - 2025-12-09

- No op release

## [0.0.21] - 2025-08-11

- No op release

## [0.0.20] - 2025-09-12

- Bump IDEA version range

## [0.0.19] - 2025-08-11

- Bump IDEA version range

## [0.0.18] - 2025-04-16

- Bump IDEA version range

## [0.0.17] - 2024-12-21

- The plugin now infers the right bazel output directory for workspace names containing `_`

## [0.0.16] - 2024-12-20

- The plugin now autodetect `WORKSPACE.bazel` and `WORKSPACE` files and will automatically 
exclude bazel output directories unless you specifically untrack the Workspace file.

## [0.0.15] - 2024-11-18

- Change the debug view as an intention instead of an action
- Sign the plugin when releasing it
- Bump IDEA version range

## [0.0.14] - 2024-11-17

- Bump to IntelliJ 2024.3 and JDK 21

## [0.0.12] - 2024-09-13

- Fix a bug for bazelproject files containing blank lines
- Bump IDEA version range

## [0.0.11] - 2024-09-12

- Additional logging

## [0.0.10] - 2024-08-28

- Change the way path resolution is done

## [0.0.9] - 2024-08-27

- Add more debug info to the debug dialog

## [0.0.8] - 2024-08-26

- Add the debug dialog

## [0.0.7] - 2024-08-23

- Support for `*.bazelproject` [files](https://ij.bazel.build/docs/project-views.html)

## [0.0.6] - 2024-08-09

- Upgrade versions range to 242.*

## [0.0.5] - 2024-08-03

- Fix the state update

## [0.0.4] - 2024-08-02

- Manage the plugin repository

## [0.0.3] - 2024-08-02

### Added

- Initial scaffold created from [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template)
- Initial support for `.managed-excludes` files
- Fix the release process
- Add a banner on `.managed-excludes` files

[Unreleased]: https://github.com/gplassard/managed-excludes/compare/v0.0.30...HEAD
[0.0.30]: https://github.com/gplassard/managed-excludes/compare/v0.0.29...v0.0.30
[0.0.29]: https://github.com/gplassard/managed-excludes/compare/v0.0.28...v0.0.29
[0.0.28]: https://github.com/gplassard/managed-excludes/compare/v0.0.27...v0.0.28
[0.0.27]: https://github.com/gplassard/managed-excludes/compare/v0.0.26...v0.0.27
[0.0.26]: https://github.com/gplassard/managed-excludes/compare/v0.0.25...v0.0.26
[0.0.25]: https://github.com/gplassard/managed-excludes/compare/v0.0.24...v0.0.25
[0.0.24]: https://github.com/gplassard/managed-excludes/compare/v0.0.23...v0.0.24
[0.0.23]: https://github.com/gplassard/managed-excludes/compare/v0.0.22...v0.0.23
[0.0.22]: https://github.com/gplassard/managed-excludes/compare/v0.0.21...v0.0.22
[0.0.21]: https://github.com/gplassard/managed-excludes/compare/v0.0.20...v0.0.21
[0.0.20]: https://github.com/gplassard/managed-excludes/compare/v0.0.19...v0.0.20
[0.0.19]: https://github.com/gplassard/managed-excludes/compare/v0.0.18...v0.0.19
[0.0.18]: https://github.com/gplassard/managed-excludes/compare/v0.0.17...v0.0.18
[0.0.17]: https://github.com/gplassard/managed-excludes/compare/v0.0.16...v0.0.17
[0.0.16]: https://github.com/gplassard/managed-excludes/compare/v0.0.15...v0.0.16
[0.0.15]: https://github.com/gplassard/managed-excludes/compare/v0.0.14...v0.0.15
[0.0.14]: https://github.com/gplassard/managed-excludes/compare/v0.0.12...v0.0.14
[0.0.12]: https://github.com/gplassard/managed-excludes/compare/v0.0.11...v0.0.12
[0.0.11]: https://github.com/gplassard/managed-excludes/compare/v0.0.10...v0.0.11
[0.0.10]: https://github.com/gplassard/managed-excludes/compare/v0.0.9...v0.0.10
[0.0.9]: https://github.com/gplassard/managed-excludes/compare/v0.0.8...v0.0.9
[0.0.8]: https://github.com/gplassard/managed-excludes/compare/v0.0.7...v0.0.8
[0.0.7]: https://github.com/gplassard/managed-excludes/compare/v0.0.6...v0.0.7
[0.0.6]: https://github.com/gplassard/managed-excludes/compare/v0.0.5...v0.0.6
[0.0.5]: https://github.com/gplassard/managed-excludes/compare/v0.0.4...v0.0.5
[0.0.4]: https://github.com/gplassard/managed-excludes/compare/v0.0.3...v0.0.4
[0.0.3]: https://github.com/gplassard/managed-excludes/commits/v0.0.3
