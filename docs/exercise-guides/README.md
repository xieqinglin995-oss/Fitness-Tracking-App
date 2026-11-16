# 动作动图

五组原创二维动作示意，由 App 同一个关节坐标模型导出为循环 GIF。App 内使用原生画布播放，可暂停、慢速和分步；这里的文件可以单独查看。

| 自重深蹲 | 标准俯卧撑 |
| --- | --- |
| ![自重深蹲](squat.gif) | ![标准俯卧撑](push-up.gif) |

| 双脚臀桥 | 死虫式：蓝色右侧、绿色左侧 |
| --- | --- |
| ![双脚臀桥](bridge.gif) | ![对侧手脚交替的死虫式](dead-bug.gif) |

轻松跑步步态示意：

![跑步](run.gif)

示意是简化的二维姿态，播放速度不代表训练节奏。动作变式、内容来源和使用边界见 [V1.3.1 动作示意与优化](../V1.3.1动作示意与优化.md)。

开发时先编译 `:app:compileDebugKotlin`，将 `app/build/tmp/kotlin-classes/debug` 和 Kotlin 2.1.20 的 stdlib JAR 加入 Java classpath，再用 JDK 17 编译执行 [ExportExerciseGuides.java](../../tools/ExportExerciseGuides.java)，唯一参数为 GIF 输出目录。导出器只读取通用动作模型，不读取健康数据或 App 数据库。
