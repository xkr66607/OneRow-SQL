# 依赖与资源说明

本项目自行编写的源代码采用 [MIT](LICENSE)。上游库、模型和字体各自保留原有版权及许可。再发布时请一并保留适用的许可文本、版权说明和上游 NOTICE。仓库中的 [Apache 2.0 全文](THIRD_PARTY/Apache-2.0.txt) 和 [字体 OFL 全文](THIRD_PARTY/NotoSerifSC-OFL.txt) 可直接查阅。

## 随源码提供的离线资源

模型目录在 [app/src/main/assets/models](app/src/main/assets/models)。三个文件均以普通 Git 对象保存，首次使用不需要连接模型服务。

| 文件 | 来源及许可 | 原样文件的 SHA-256 |
| --- | --- | --- |
| vosk-model-small-cn-0.22.zip | [Vosk 中文小模型清单](https://alphacephei.com/vosk/models) · [原包](https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip) · Apache-2.0 | `3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba` |
| chi_sim.traineddata | [tessdata_fast 简体中文](https://github.com/tesseract-ocr/tessdata_fast/blob/87416418657359cb625c412a48b6e1d6d41c29bd/chi_sim.traineddata) · Apache-2.0 | `a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730` |
| eng.traineddata | [tessdata_fast 英文](https://github.com/tesseract-ocr/tessdata_fast/blob/87416418657359cb625c412a48b6e1d6d41c29bd/eng.traineddata) · Apache-2.0 | `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2` |

标题字由 [Noto Serif SC](https://github.com/google/fonts/tree/main/ofl/notoserifsc) 截取字形并固定字重，修改后名称为 Shiwen Display，按 SIL Open Font License 1.1 分发。参见 [字体处理脚本](tools/subset_title.py) 和 [字体文件](app/src/main/res/font/shiwen_display.ttf)。首页插画的生成方式和完整提示见 [插画记录](docs/illustration.md)。

## 构建及运行依赖

- [Gradle Wrapper](https://github.com/gradle/gradle/tree/v8.13.0) 和 [Android Gradle Plugin](https://developer.android.com/build) 用于构建。Gradle 发行包校验和见 [Wrapper 配置](gradle/wrapper/gradle-wrapper.properties)。
- [Kotlin](https://github.com/JetBrains/kotlin)、[协程](https://github.com/Kotlin/kotlinx.coroutines)、[序列化](https://github.com/Kotlin/kotlinx.serialization)、[AndroidX](https://android.googlesource.com/platform/frameworks/support/) 和 [Material 图标](https://github.com/google/material-design-icons) 按各项目的 Apache-2.0 等许可使用。
- Android 本地转写使用 [Vosk API](https://github.com/alphacep/vosk-api)，通过 [JNA](https://github.com/java-native-access/jna/blob/master/LICENSE) 加载，JNA 选用 Apache-2.0 许可。
- 本地 OCR 通过 [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) 调用 [Tesseract](https://github.com/tesseract-ocr/tesseract)。含 [Leptonica](THIRD_PARTY/Leptonica.txt)、[libpng](THIRD_PARTY/libpng.txt)、[JPEG](THIRD_PARTY/IJG.txt) 原生组件。许可文件取自 [Tesseract4Android 4.9.0 源码](https://github.com/adaptech-cz/Tesseract4Android/tree/4.9.0/tesseract4android/src/main/cpp)，随安装包一并提供。This software is based in part on the work of the Independent JPEG Group.
- [JUnit 4](https://github.com/junit-team/junit4) 和 AndroidX Test 只用于测试。实际依赖版本以 [app/build.gradle](app/build.gradle) 和 [core/build.gradle](core/build.gradle) 为准。

Node 网关使用内置模块。仓库不包含 DeepSeek 或 Ollama 的模型权重、服务器密钥、机构课件或真实学生数据。示例中的报道、人物、档案与答卷是为教学编写的虚构材料。

## 网页版

- [React 与 React DOM](https://github.com/facebook/react) 和 [Zod](https://github.com/colinhacks/zod) 使用 MIT 许可。图标来自 [Lucide](https://github.com/lucide-icons/lucide)，采用 ISC 许可，部分图标保留 Feather 的 MIT 声明。
- [PDF.js](https://github.com/mozilla/pdf.js)、[Tesseract.js 及其内核](https://github.com/naptha/tesseract.js) 使用 Apache-2.0 许可。PDF 字体、颜色配置及解码器随原目录保留各自的声明。浏览器本机识别使用上面列出的两份 traineddata。
- 依赖版本见 [Web 锁文件](web/package-lock.json)。生产构建在“设置与隐私 → 关于拾问”提供第三方许可与资源声明。模型服务口令及厂商密钥均不包含在静态包内。

### Beta 4 本机视频和转写

- 普通话离线转写使用 [vosk-browser 0.0.8](https://github.com/ccoreilly/vosk-browser)（Ciaran O'Reilly，Apache-2.0）发布包中的 WebAssembly 与脚本，原文件复制到 `pack/vosk.js`。模型取自上表同一份 Vosk 中文模型，构建时转为浏览器需要的 tar.gz 目录结构，保留模型参数。相关说明和 `pack/Apache-2.0.txt` 随离线包保留。
- 视频解封装使用 [Mediabunny 1.66.8](https://github.com/Vanilagy/mediabunny/tree/v1.66.8)，采用 MPL-2.0。上游源码可从[对应版本发布包](https://registry.npmjs.org/mediabunny/-/mediabunny-1.66.8.tgz)取得。没有改写上游源码文件。构建产物中相应代码继续遵循 MPL-2.0，全文见 `pack/mediabunny-MPL-2.0.txt`。浏览器自身提供媒体解码能力。
- [fflate](https://github.com/101arrowz/fflate) 与 [uuid](https://github.com/uuidjs/uuid) 采用 MIT 许可，版本由 Web 锁文件固定。随站提供的组件许可汇总见 `vendor-licenses.txt`。FFmpeg 和语音合成引擎仅用于制作本机测试样本或演示，不随应用复制。
- [自编讲义与链接目录](resources/handbook.json)中外部条目只记录标题、访问条件、查验信息和链接。链接目标的内容与商标归各权利人所有，未纳入本项目的开源许可。

### Beta 5 本机演示文稿导出

- [PptxGenJS 4.0.1](https://www.npmjs.com/package/pptxgenjs/v/4.0.1) 与 [JSZip 3.10.1](https://www.npmjs.com/package/jszip/v/3.10.1) 分别来自发布包的 `dist/pptxgen.min.js` 与 `dist/jszip.min.js`，使用 MIT 许可。JSZip 包内还含 pako、lie、immediate 与 setImmediate。版权和许可文本随两端使用的 [本地脚本](app/src/main/assets/research/pptx.vendor.js) 一并保留。合并时统一行尾，去掉调试映射注释。对 PptxGenJS 做了一处本地修正，内容类型清单仅在首张幻灯片登记共用的唯一母版，避免为后续页声明不存在的母版。没有加载远端代码。
- 两端通过 [同一导出程序](app/src/main/assets/research/powerpoint.js) 将确认后的内容交给上述库，使用原生文本框和讲者备注。[PptxGenJS 导出接口](https://gitbrent.github.io/PptxGenJS/docs/usage-saving) 提供本地二进制输出。
