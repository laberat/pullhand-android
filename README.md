# PullHand for Android

原生 Android 下拉刷新组件，最低支持 Android 8.0（API 26）。小手跟随下拉伸出，等待时探向两侧，刷新后合拢手指，把页面拽回去。小手从手臂到指尖共用一条可变形的贝塞尔轮廓。页面快照和高分辨率的褶皱明暗图随同一块布面变形，握点先收紧，两侧的褶峰随后抬起。

动作参考 [FlowLab](https://www.flowlab.im/assets/pullhand) 和 [X 上的演示](https://x.com/dev_TEMITAYO/status/2127326779236884851/video/1)。

## 运行 Demo

[真机实录](demo/pullhand-android.mp4)展示一次完整的刷新。[握持瞬间的原尺寸截图](demo/pullhand-grip.png)可以放大查看指尖和折脊。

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
- 小手的轮廓可在 `HandDrawing.java` 中调整。修改布面高度模型后，运行 `tools/bake-pullhand-cloth.sh` 重新生成高度和光照图。此步骤需要 C++17 和 FFmpeg，日常 Android 构建直接使用已生成的资源。
