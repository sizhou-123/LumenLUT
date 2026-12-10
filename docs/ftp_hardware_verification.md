# A7C II + 红米 K90 至尊版 / Windows FTP、FTPES 配置与实机验证手册

2026-11-26。硬件状态为 **UNVERIFIED_ON_HARDWARE**。当前已完成 Windows 本机回环传输。相机和手机联测留待设备方便连接时进行。

## 已取得的证据

| 场景 | 实际操作与结果 |
| --- | --- |
| Windows 明文 FTP | 接收服务只监听 127.0.0.1。客户端先发送一份 65536 字节的截短文件，服务器报告传输完成，接收校验因哈希不符拒绝。重新连接后整文件重传并顺序上传 3 份历史实拍 ARW。3 份均匹配源文件 SHA-256，完整显影尺寸均为 7040 × 4688。 |
| Windows 显式 FTPES | 客户端校验临时测试 CA、服务端证书与 IP 地址，并对数据连接启用 PROT P。重复截短、重连、完整上传试验，1 份历史 ARW 校验通过。初次证书缺少 Authority Key Identifier，Python 严格验证拒绝握手。修复证书扩展后通过。测试密钥随临时目录清理。 |
| 真机 | 本轮拍摄、手机热点、同一路由器、息屏收件、连拍队列、相机断线恢复和机身证书导入均待测。上表的重新连接由电脑客户端发起。 |

[FTP 文件与哈希](../.work/phase3b-20261126-105037/loopback.json) · [FTPES 文件与哈希](../.work/phase3b-20261126-105037/ftpes-final.json) · [回归日志](../.work/phase3b-20261126-105037/regression.log)

## 设备就绪后的配置

1. 红米和相机先接入同一个可信 Wi-Fi，记录手机在该网络上的地址。第二轮再改用红米个人热点，由相机加入。每次切换网络都重新核对地址和端口。
2. 手机上使用现成的 Android FTP 服务，例如 FTPHUB。选空收件目录，允许写入，设独立测试账号、密码和端口（例如 2121）。仅向本次私有网络开放。验证期间保持服务运行、先亮屏，不设路由器端口转发。记录应用、系统、服务器配置和是否支持显式 TLS。[FTPHUB](https://github.com/yeefyfee/FTPHUB)
3. 如需先排查相机侧，可用 Windows 上的 FileZilla Server 建立相同测试账号和空收件目录。监听所用局域网地址，将控制端口及服务器选定的被动数据端口范围限定在专用网络、相机来源地址。完成后停用测试监听。记录服务器日志和成功关闭的数据传输。此步骤可帮助定位问题，手机验收另做。
4. 相机进入「网络 → FTP传输 → FTP传输功能」，登记服务器地址、控制端口、目标目录及测试账号。首次明文验证仅在隔离可信网络内进行。打开 FTP 功能和自动 FTP 传输，静态影像自动目标选「全部」。拍摄格式设 RAW+JPEG，「RAW+J/H传输目标」选 RAW。拍第一张前核对没有把目标设成仅保护影像。[自动传输](https://helpguide.sony.net/di/ftp_2360/v1/zh-cn/contents/auto_transfer.html) · [RAW/JPEG 目标](https://helpguide.sony.net/di/ftp_2360/v1/zh-cn/contents/target_file_setting.html)
5. FTPES 单独做一轮。使用明确支持显式 FTPS 的接收服务，配置服务端证书和私钥，证书 SAN 对应相机实际使用的主机名或 IP。相机使用安全协议并验证证书。需要导入测试 CA 时，先确认当前信任配置允许更新并备好恢复所需的原 CA。按 Sony 指南将根证书以 PEM 格式命名为 cacert.pem，放在存储卡根目录，通过「网络 → 网络选项 → 导入根证书 → FTP功能」导入。只复制公开根证书。记录相机固件、导入结果、握手及收件结果。若该手机服务只提供 FTP/SFTP，则保留 FTPES 待测，改用支持显式 FTPS 的服务验证。[Sony 根证书指南](https://helpguide.sony.net/di/ftp_2360/v1/zh-cn/contents/root_certificate.html) · [服务器连接](https://helpguide.sony.net/di/ftp_2360/v1/en/contents/FTP_server_connection.html)

## 实机验收与结果登记

每组用新的空收件目录，保留卡内 RAW。记录机身传输结果、服务端完成事件及实际收件时间。单张通过后再增加负载。

| 待测场景 | 通过条件 | 本次状态 |
| --- | --- | --- |
| 同一 Wi-Fi、手机热点 | 各拍一张，手机均自动收到对应完整 ARW | 待测 |
| RAW+JPEG 文件选择 | 分别选择仅 RAW 和 RAW+JPEG，核对实际格式及数量 | 待测 |
| 连拍、息屏 | 记录实际快门数，比较卡内和手机端文件名、数量、体积与哈希，记录队列排空时间 | 待测 |
| 断网恢复 | 传输中临时断开网络，再恢复，记录相机是否自动补传及重复或残缺文件。单独记录是否观察到整文件重传或字节续传 | 待测 |
| 显式 FTPS | 相机验证证书成功，手机收到可完整解码且哈希一致的 ARW | 待测 |

将本组手机收件原样复制到 E 盘独立目录，把相机卡中本组对应的 ARW 原件单独复制到另一个目录。以下 PowerShell 命令从仓库根目录运行。先替换示例路径。

~~~powershell
$originals = (Get-ChildItem -LiteralPath 'E:/本组相机原件' -Filter '*.ARW' -File).FullName
.venv/Scripts/python -B scripts/verify_ftp_inbox.py 'E:/本组手机收件' @originals
~~~

退出码 0 表示该组 ARW 的文件集合、逐文件 SHA-256 和完整显影均通过。脚本只读文件。JPEG 数量、重复文件、未完成临时文件和服务器完成事件另行核对；缺少卡内原件时将哈希一项记为待核验。将每组结果、退出码与脱敏后的设备日志登记于本页，再决定阶段验收。

## 复跑本机探针

运行目录下 deps 为 pyftpdlib 2.1.0，tlsdeps 为隔离安装的 TLS 依赖。指定尚不存在的收件目录，每次运行使用新目录。探针结束时自动停止监听。

~~~powershell
$d = (Resolve-Path '.work/phase3b-20261126-105037').Path
$env:PYTHONPATH = "$d/deps;$d/tlsdeps"
$raw = '.work/usb-frame-20261125T145604761565Z/DSC01921.ARW'
.venv/Scripts/python -B scripts/phase3b_loopback.py "$d/recheck-ftp" $raw
.venv/Scripts/python -B scripts/phase3b_tls_loopback.py "$d/recheck-ftpes" $raw
~~~
