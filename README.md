# PullHand for Android

一个带小手抓布动效的下拉刷新组件，支持 Android View 和 Jetpack Compose，最低 Android 8.0（API 26）。在列表顶部下拉，小手会伸出，抬起后分别到左右两处探一探。刷新完成时，三根手指先卷起，拇指扣住后把页面拽回顶部。抓点附近的文字、色块和褶皱会一起变形。

## 真机演示

| Android View | Jetpack Compose |
| :---: | :---: |
| [![View 下拉刷新，指尖抓住纸页并带起褶皱](demo/view-preview.gif)](demo/pullhand-android.mp4) | [![Compose 下拉刷新，LazyColumn 随布面收拢](demo/compose-preview.gif)](demo/pullhand-compose.mp4) |
| [查看原尺寸 MP4](demo/pullhand-android.mp4) | [查看原尺寸 MP4](demo/pullhand-compose.mp4) |

两段录像均来自「纸上色谱」Demo。可以放大[抓握瞬间的真机截图](demo/pullhand-grip.png)查看指尖和布面折边。

## 运行 Demo

**直接安装** · 在 [GitHub Releases](https://github.com/laberat/pullhand-android/releases/latest) 下载已签名的 Demo APK，支持 Android 8.0（API 26）及以上。发布版使用独立包名，可与本地调试版共存。

**从源码运行** · 用 Android Studio 打开项目，选择 `app` 运行。也可以用 JDK 17 和 Android SDK 36 从命令行构建。

```sh
./gradlew :app:assembleDebug :pullhand:assembleRelease :pullhand-compose:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

打开「纸上色谱」，在列表顶部向下拖到「松手换色」再松开，约 1.7 秒后会换一组配色。轻拉会回弹。「刷新」按钮可以触发同一段动效。点「Compose 版」或「View 版」可切换实现。

## 接入项目

将需要的模块加入宿主工程的 `settings.gradle(.kts)`，然后在使用组件的模块中添加项目依赖。View 只需要 `:pullhand`。Compose 需要同时包含 `:pullhand` 和 `:pullhand-compose`，并在宿主启用 Compose 及其编译插件。

| 使用方式 | Gradle 依赖（Kotlin DSL） | 示例源码 |
| --- | --- | --- |
| Android View | `implementation(project(":pullhand"))` | [MainActivity.java](app/src/main/java/com/example/pullhand/demo/MainActivity.java) |
| Jetpack Compose | `implementation(project(":pullhand-compose"))` | [ComposeDemoActivity.kt](app/src/main/kotlin/com/example/pullhand/demo/ComposeDemoActivity.kt) |

Release AAR 分别生成在各库模块的 `build/outputs/aar/`。如果手动复制 Compose AAR，还需要一起引入 View AAR、Compose Foundation 和相应依赖。项目依赖会自动处理这些关系。目前通过源码或 Release 中的 AAR 接入。

### Android View

`PullHandLayout` 包裹一个直接子 View。下面的 `scrollView` 是已有的滚动容器，`slotY` 和 `gap` 都是像素。Demo 将手的起点放在状态栏下方 9 dp，纸面再向下留 7 dp。

```java
PullHandLayout pullHand = new PullHandLayout(context);
pullHand.setTopAnchor(slotY);
FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
params.topMargin = slotY + gap;
pullHand.addView(scrollView, params);

pullHand.setOnRefreshListener(completion -> {
    // 将 completion.complete() 接到业务加载的成功和失败回调，任一线程均可调用。
    loadPageAsync(completion::complete);
});
```

列表嵌在其他布局中时，用 `setCanScrollUpCallback()` 查询实际列表能否继续向上滚动。按钮可在主线程调用 `refresh()`。需要在动效收完后更换页面数据时，可监听 `setOnStateChangedListener()` 的 `IDLE` 状态。

### Jetpack Compose

`PullHandRefresh` 通过嵌套滚动配合 `LazyColumn` 或 `verticalScroll`。让外层与列表使用相同的纸色，把安全区域的 padding 放在组件外。

```kotlin
import com.example.pullhand.PullHandRefresh
import com.example.pullhand.rememberPullHandState

// 在 @Composable 函数中
val state = rememberPullHandState()
PullHandRefresh(
    state = state,
    onRefresh = { repository.reload() },
    modifier = Modifier.fillMaxSize().background(paper),
) {
    LazyColumn(Modifier.fillMaxSize().background(paper), overscrollEffect = null) {
        items(colors) { color -> ColorRow(color) }
    }
}
```

`onRefresh` 是挂起函数。业务层可以在里面处理加载失败，函数正常返回后开始收拢。组件离开组合时协程会取消。按钮可调用 `state.refresh()`，当前阶段可从 `state.phase` 读取。`topAnchor` 和 `contentGap` 用于调整出手位置和纸面间距。

## 动画与内容快照

两种实现共用[手型绘制](pullhand/src/main/java/com/example/pullhand/HandDrawing.java)、[摸索动作曲线](pullhand/src/main/java/com/example/pullhand/HandSearch.java)和[抓握与收拢时序](pullhand/src/main/java/com/example/pullhand/PullHandScene.java)。收拢时截取一次页面顶部最多 292 dp 的内容，随高分辨率褶皱明暗图一起变形。其余页面继续实时绘制。系统关闭动画时会跳过摸索和收拢。

快照适用于普通页面内容。独立 `Surface` 输出的视频或相机画面不能进入快照。View 子树只能用硬件 Canvas 绘制，或 Compose 图层无法读回时，组件会使用实时页面完成回收。

布面高度图和光照图已随库附带。修改[布面模型](tools/bake-pullhand-cloth.cpp)后，运行 `tools/bake-pullhand-cloth.sh` 重新生成资源，此步骤使用 C++17 和 FFmpeg。

## 验证

```sh
./gradlew :app:lintDebug :pullhand:lintRelease :pullhand-compose:lintRelease
./gradlew :app:connectedDebugAndroidTest
```

第二条命令需要连接 Android 设备或启动模拟器，覆盖硬件位图内容、快照失败回退及滚轮输入。[真机回归测试](app/src/androidTest/kotlin/com/example/pullhand/PullHandRegressionTest.kt)

## 来源与授权

手的轮廓和布面模型在仓库中绘制和生成，两段演示录自本项目的 Android App。交互的视觉参考来自 [FlowLab Pullhand](https://www.flowlab.im/assets/pullhand) 和 [dev_TEMITAYO 的演示](https://x.com/dev_TEMITAYO/status/2127326779236884851/video/1)。

本项目的组件和演示采用 [Apache License 2.0](LICENSE)。仓库附带的 Gradle Wrapper 保留其 Apache-2.0 许可声明。
