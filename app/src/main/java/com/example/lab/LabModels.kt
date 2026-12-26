package com.example.lab

/**
 * 第 1 节：课堂实验数据模型（共 7 个实验，支持真车与虚拟小车）
 */
data class LabExperimentSpec(
    val id: Int,
    val title: String,
    val oneSentenceGoal: String,
    val involvesMotion: Boolean,
    val requiresBuiltinProtocol: Boolean,
    val preparationText: String,
    val expectedPhenomenon: String,
    val principleExplanation: String
) {
    companion object {
        val ALL: List<LabExperimentSpec> = listOf(
            LabExperimentSpec(
                id = 1,
                title = "实验 1：连接，让喇叭响一声",
                oneSentenceGoal = "连接小车并发送 8 字节喇叭控制帧，验证下行通信链路畅通。",
                involvesMotion = false,
                requiresBuiltinProtocol = true,
                preparationText = "连接真实蓝牙小车（并确认小车开关已打开）或直接连接虚拟小车；确保当前协议为内置档案「黑马赛车杯·手柄帧」。",
                expectedPhenomenon = "点击发送按钮后，小车蜂鸣器/喇叭响一声（持续约 300ms），虚拟小车俯视图同步闪烁声波圈。",
                principleExplanation = "内置控制帧共 8 个字节（DD 77 X Y A B C D），其中第 7 个字节 C 控制喇叭：01 表示响，00 表示静音。安全规范要求先发 3 帧空档帧解锁，再连发约 300ms 喇叭帧，最后发空档帧收尾。"
            ),
            LabExperimentSpec(
                id = 2,
                title = "实验 2：读懂小车的回传",
                oneSentenceGoal = "实时观察小车每 200ms 上传的 T,1,... 遥测文本行与各字段含义。",
                involvesMotion = false,
                requiresBuiltinProtocol = true,
                preparationText = "保持小车连接（真车或虚拟小车）。若连真车，可将手挡在车头超声波传感器前移动；若连虚拟小车，可拖动下方“模拟手挡距离”滑杆。",
                expectedPhenomenon = "页面实时刷新最近一行 T,1,... 原始文本，且解析表中的“距离”随手（或模拟滑杆）的位置实时变化。",
                principleExplanation = "回传是以 \\r\\n 结尾的 ASCII 文本行，字段用英文逗号分隔，单片机每 200ms 发送一行（格式：T,1,序号,模式,运动,占空比,距离mm,测距状态,停车原因,电池mV,自动状态）；当传感器未就绪或无数据时对应字段为 -1。"
            ),
            LabExperimentSpec(
                id = 3,
                title = "实验 3：一个控制帧是怎么拼出来的",
                oneSentenceGoal = "用手动帧编辑器调节 X/Y 与 A/B/C/D，对比理论方向/占空比与实际遥测。",
                involvesMotion = true,
                requiresBuiltinProtocol = true,
                preparationText = "本实验会让小车车轮转动！请先把小车架空，轮子离地，并勾选下方“我已架空”复选框。",
                expectedPhenomenon = "调节 X、Y 滑杆（如 X=−100 时第 3 字节显示 9C）并按住“按住发送”，实际遥测里的运动方向和占空比与公式计算出的理论预期完全一致，松手后立即归零停止。",
                principleExplanation = "X、Y 是有符号单字节整数（二进制补码表示，例如 −1 是 FF，−100 是 9C）；运动方向由摇杆角度所在的 8 个 45° 扇区决定；|X| 和 |Y| 都不超过 20 时属于中心死区；车端占空比按公式 L × (max(|X|,|Y|) − 20) ÷ 80 计算。"
            ),
            LabExperimentSpec(
                id = 4,
                title = "实验 4：丢信号保护",
                oneSentenceGoal = "验证虚拟小车或相符固件手动控制模式的 500ms 失联保护及空档帧解锁；不是巡线或自主模式停车验证。",
                involvesMotion = true,
                requiresBuiltinProtocol = true,
                preparationText = "本实验仅用于手动模式，会发送前进帧！请先把小车架空，轮子离地，并勾选下方“我已架空”复选框。实车请准备物理停车手段，断开蓝牙不能代替停车。",
                expectedPhenomenon = "在对应手动模式下，停止发送约 0.5 秒（500ms）后，预期车端报告停车原因 3（蓝牙信号丢失）；上锁后先发空档帧才可解锁。需结合遥测及实际车轮观察验证，手机计时不证明真车已停。",
                principleExplanation = "对应固件手动模式超过 500ms 未收到有效控制会执行停车与上锁，App 手动模式按配置持续发送控制帧。该规则不适用于 LINE 巡线或 AUTO 自主模式，这些模式可能断连后继续运动。"
            ),
            LabExperimentSpec(
                id = 5,
                title = "实验 5：非法帧会被忽略",
                oneSentenceGoal = "故意发送超出范围的 A=2、X=120 或错误帧头，观察车端的数据校验。",
                involvesMotion = true,
                requiresBuiltinProtocol = true,
                preparationText = "请先把小车架空，轮子离地，并勾选下方“我已架空”复选框。",
                expectedPhenomenon = "依次点击发送 A=2 的帧、X=120 的帧、帧头写错的帧，小车没有任何反应，遥测里的动作与占空比保持不变。",
                principleExplanation = "单片机接收程序会严格检查每一帧：帧头必须是 DD 77，A/B/C/D 只能是 0 或 1，X 和 Y 必须在 −100 到 100 之间；任何一项不合格就整帧丢弃。这是通信协议中“数据合法性校验”的基础。"
            ),
            LabExperimentSpec(
                id = 6,
                title = "实验 6：管理帧与 CRC 校验",
                oneSentenceGoal = "观察 DD 78 握手管理帧的 CRC-8 计算过程，对比正确 CRC 与错误 CRC 的应答差异。",
                involvesMotion = false,
                requiresBuiltinProtocol = true,
                preparationText = "保持小车连接（真车或虚拟小车），确保使用标准协议。",
                expectedPhenomenon = "发送正确 CRC 的握手帧（OP=1，ARG=0）后收到应答行 A,序号,1,0；点击“故意算错 CRC 再发一次”后，车端丢弃该帧，不会收到任何应答。",
                principleExplanation = "CRC-8（多项式 0x07，初值 0x00，对前 7 个字节计算）能可靠检测无线传输中的比特翻转错误；序号（SEQ）让接收端能够识别重发命令并原样带回在应答 A,序号,1,0 中。"
            ),
            LabExperimentSpec(
                id = 7,
                title = "实验 7：我的协议自查",
                oneSentenceGoal = "连接虚拟小车逐一测试学生动作型档案中的每个指令，区分配置问题与代码问题。",
                involvesMotion = true,
                requiresBuiltinProtocol = false,
                preparationText = "请先把小车架空，轮子离地，并勾选下方“我已架空”复选框；选择你自己的动作型协议档案并连接虚拟小车。",
                expectedPhenomenon = "逐个点击页面上每个已配置动作的“发送”按钮，虚拟小车能准确识别出对应动作并累加计数。",
                principleExplanation = "先在虚拟小车环境里验证 App 端的协议配置（字符、HEX、结尾符、发送方式），全部通过后再连真车做协议向导，能快速区分是“App 配置写错了”还是“单片机串口解析代码写错了”。"
            )
        )
    }
}
