# 图片记账与 YOLO 接口

在「记账 → 图片记账」选择一张包含单笔账单的图片。应用本地识别文字，打开与手动记账共用的核对表单。金额、日期等字段缺失或冲突时会提示用户核对。核对时可查看原图。点击「保存账目」后，才会通过账本仓库写入一笔记录。

图片选择器只授予所选文件的访问权限。应用会限制图片大小（20 MB、4000 万源像素），并把用于核对的副本保存在私有缓存里。保存、关闭记账页或成功替换图片后会清理该副本。长图由 OCR 分段处理。

## 从图片到草稿

1. `ImageEntry` 用系统的 `PickVisualMedia` 取得图片 URI，调用 `RecognitionViewModel.recognize(uri)`。
2. `ReceiptImageReader.readForSession(uri)` 检查大小，处理 EXIF 方向并解码。配置账单专用模型时，`YoloReceiptDetector.locate(context, bitmap)` 用 LiteRT 的 TensorFlow Lite Interpreter 在设备上推理，返回原图坐标系中的账单框。
3. YOLO 对每个预测输出位置及账单类别分数。应用按阈值筛选，并用交并比去掉指向同一张账单的重叠框。检测到两个独立的框时，提示「您选择的图片可能包含多笔账单，请裁剪或重选」。
4. 其余图片交给 ML Kit 中文 OCR。OCR 返回文字及坐标，`ReceiptParser.singleDraft(lines)` 根据文字位置及账单结构判断是否存在多笔交易，再提取唯一账单的字段。使用完整图片可保留交易状态、币种和其他上下文。
5. 页面通过 `RecognitionViewModel.state` 和 `busy` 展示状态，核对表单使用 `updateDraft(draft)` 保存编辑状态。只有用户确认保存时，页面才调用正常记账接口。选图取消或新图识别失败时，当前草稿会保留。

## 接入 YOLO 模型

当前仓库提供 Android 推理接口。默认构建走现有 OCR 路径，因为仓库尚无经过验证、可分发的账单专用权重。部署时，把符合以下契约的模型放到 `app/src/main/assets/receipt-yolo.tflite`，重新构建 APK 即可。缺少模型、模型加载失败或没有可靠检测框时，继续使用完整图片 OCR 和布局判断。

| 项目 | 契约 |
| --- | --- |
| 任务 | 单类目标检测，唯一类别为完整账单区域 `receipt` |
| 输入 | FLOAT32 NHWC，形状 `[1,640,640,3]`，RGB 归一化至 0–1 |
| 预处理 | 等比缩放且居中，空白边补 RGB 114 |
| 输出 | FLOAT32 `[1,5,N]`，依次为归一化 `cx, cy, width, height` 与已经过 sigmoid 的类别分数 |
| 后处理 | 置信度 ≥ 0.55，IoU > 0.45 的后续框被抑制，最多返回两个独立框 |

可使用单类 Ultralytics YOLOv8 Detect 权重导出浮点 TFLite。示例里的 `best.pt` 应来自使用获准账单图像训练的模型。导出后请核对张量形状与坐标约定，并确认框架及模型权重的分发许可。

```bash
yolo export model=best.pt format=tflite imgsz=640 batch=1 half=False int8=False nms=False
```

直接调用检测器时，传入已经转正的 Bitmap，在后台线程执行。方法返回零到两个 `RectF`，坐标单位为传入图片的像素。调用方负责 Bitmap 的生命周期，检测器负责关闭 Interpreter。

```kotlin
val boxes = withContext(Dispatchers.Default) {
    YoloReceiptDetector.locate(context, uprightBitmap)
}
```

部署模型前，用独立的账单截图检查单笔误判为多笔的比例、多笔漏检及原有 OCR 字段准确率。分别覆盖支付成功、待支付、失败及取消交易。设备端入口冒烟用例为 `ReceiptUiTests`，使用虚构图片验证识别、确认保存和多账单提示。`YoloReceiptDetectorTest` 使用测试 APK 中仅含固定预测的 TFLite 夹具，验证模型加载、坐标还原与重叠框抑制。该夹具只用于验证接口。

[Ultralytics 目标检测](https://docs.ultralytics.com/tasks/detect/) · [Ultralytics 导出文档](https://docs.ultralytics.com/modes/export/) · [ML Kit Android 文字识别](https://developers.google.com/ml-kit/vision/text-recognition/v2/android)
