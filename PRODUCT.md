# vivo 应用 144Hz

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

KSU 模块的本地 WebUI，静态 HTML、CSS、JavaScript；通过管理器提供的 root shell 调用模块脚本。

## Users

使用 vivo 手机和 KSU 的机主，希望按应用选择 144Hz，当前目标包括恋与深空。

## Product Purpose

搜索并勾选用户应用，保存后立即更新 vivo RMS 策略；取消选择可以恢复。

## Operating Context

从 KSU 模块页面打开，主要在手机上操作。显示应用名称和包名，默认不列出系统应用。

## Capabilities and Constraints

刷新率策略与游戏实际渲染帧率分开。系统温控和电量策略保留。无常驻轮询进程。配置在 root 方案重新加载模块后自动应用；云策略更新时可能需要手动重新应用。

## Product Principles

- 使用熟悉的设置列表，搜索与勾选为主要操作。
- 保存结果经过系统策略回读验证。
- 不把选择状态说成游戏实际已达到 144 帧。
