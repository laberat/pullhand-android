# PullHand for Android

原生 Android 下拉刷新组件，最低支持 Android 8.0（API 26）。在 [FlowLab 的 Pullhand 视频](https://www.flowlab.im/assets/pullhand) 中，小手会随下拉伸出，等待时摇晃，刷新后握住页面并把它拽回去。Android 版本用 Canvas 绘制手和光影，收拢时用网格扭曲页面顶部，让页面内容与褶皱一起移动。

## 运行 Demo

可以先看[模拟器实录](demo/pullhand-android.mp4)。

用 Android Studio 打开项目，运行 `app`。也可以用 JDK 17 或以上及 Android SDK 36 构建。

```sh
./gradlew :app:assembleDebug :pullhand:assembleRelease
```

- Demo APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
- 组件 AAR 位于 `pullhand/build/outputs/aar/pullhand-release.aar`。

打开「纸上色谱」，在列表顶部向下拖动，看到「松手换色」后松手。轻拉松手只会回弹。「刷新」按钮也会播放完整动效。Demo 在本地模拟约 1.7 秒的刷新，并循环切换主色和色卡顺序。

## 接入组件

引入 `:pullhand` 模块或 AAR，把滚动内容作为 `PullHandLayout` 的单个直接子 View。手的起点由 `setTopAnchor()` 以像素设置。Demo 将起点 `slotYPx` 放在状态栏下方 9 dp，纸页与起点的间距 `gapPx` 为 7 dp。

```java
PullHandLayout pullHand = new PullHandLayout(context);
FrameLayout.LayoutParams content = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
content.topMargin = slotYPx + gapPx;
pullHand.setTopAnchor(slotYPx);
pullHand.addView(scrollView, content);

pullHand.setOnRefreshListener(completion -> {
    // 用项目现有的数据加载方式发起刷新。
    // 在成功和失败的回调中都调用 completion.complete()。
});
```

- `refresh()` 可从按钮或其他 UI 入口触发刷新。
- `setOnStateChangedListener()` 可同步刷新提示。可在 `IDLE` 时替换页面数据，使回收动效与内容更新自然衔接。
- 滚动列表包在其他布局里时，用 `setCanScrollUpCallback()` 查询实际列表的滚动状态。
- 褶皱使用普通 View 的绘制快照。通过独立 Surface 输出的内容无法进入这个快照。
