# 第三方接口

- KSU WebUI：使用管理器的 `ksu.exec` JavaScript 桥接接口。没有打包 KernelSU 的实现代码或 npm 依赖。官方接口说明：https://kernelsu.org/guide/module-webui.html
- Android SDK：构建时使用 SDK stub，运行时调用系统实现，没有打包 SDK 或系统框架。
- vivo RMS：在设备上加载原装 `/system/framework/vivo-services.jar`，模块中不分发 vivo 系统文件。

WebUI 字体由系统提供，没有远程字体、统计、网络请求或第三方静态资源。
