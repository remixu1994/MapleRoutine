# 场景与动作 · v6

手机端仍会根据当前状态、前序操作和控制权限过滤动作。

|标识|功能|来源|预期|条件|远程支持|证据|
|---|---|---|---|---|---|---|
|team.open|打开组队|home, shortcut|grouped, solo|握手图标与右上菜单同时可见|可申请|device|
|team.leave|退出当前队伍|grouped|team_exit, solo|组队页签选中，退队图标和文字同时匹配且位置唯一|可申请|device|
|daily.open|切到日常助手|solo|shortcut, daily|创建、自动加入、寻找队伍和日历图标同时可见|可申请|device|
|daily.execute|执行每日任务与玩法|shortcut|start_multi, start_single|已检查退队，匹配快捷栏文字和日历，避开计数器|可申请|legacy|
|daily.start|从设置面板启动|daily|start_multi, start_single|仅完整面板，核对标题和开始按钮|可申请|legacy|
|daily.confirm|确认开始游戏内日常|start_multi, start_single|progress, commission, completed, home|本轮已请求执行，核对正文和双按钮。回到主界面不能证明完成|可申请|legacy|
|daily.done|关闭日常完成提示|completed|home|仅日常助手全部完成，排除每周任务和训练提示|可申请|legacy|
|menu.open|全部菜单|home, shortcut, grouped, solo|menu|主界面右上角末位三横线，其他快捷按钮可自定义|可申请|device|
|settings.open|打开环境设置|menu|settings|右侧菜单已展开，右下角齿轮|仅登记|legacy|
|account.exit|退出当前游戏账号|settings|exit_confirm|仅多账号调度，已确认角色归属和日常完成|仅登记|legacy|
|account.confirm|确认退出|exit_confirm|login, privacy|仅多账号离开阶段，单独核对退出正文|仅登记|legacy|
|team.confirm_leave|确认退出队伍|team_exit|solo|刚点击退出队伍并识别退队正文，确认允许退队后执行|可申请|device|
|team.cancel_leave|取消退队|team_exit|grouped|仅打开页面，不操作页内功能|仅登记|visible_only|
|team.create|打开创建队伍选项|solo|team_create|仅打开页面，不操作页内功能|仅登记|device|
|team.approval|队长接受组队|team_create|team_review|仅在明确允许建队时选择，避免自动招募|仅登记|device|
|team.create_confirm|创建队伍|team_review|grouped|需明确授权；仅实测队长接受组队模式|仅登记|device|
|team.auto_join|自动加入|solo|grouped|可能直接加入队伍，禁止用作浏览入口|仅登记|visible_only|
|team.find|寻找队伍|solo|unknown|未核实是否会开始匹配|仅登记|visible_only|
|guild.tasks|公会任务|guild, guild_achievements, guild_build, guild_skills, guild_board|guild_tasks|仅识别公会左侧导航，不执行任务、不填写留言|仅登记|device|
|guild.achievements|公会成就|guild, guild_tasks, guild_build, guild_skills, guild_board|guild_achievements|仅识别公会左侧导航，不执行任务、不填写留言|仅登记|device|
|guild.build|公会建筑|guild, guild_tasks, guild_achievements, guild_skills, guild_board|guild_build|仅识别公会左侧导航，不执行任务、不填写留言|仅登记|device|
|guild.skills|公会技能|guild, guild_tasks, guild_achievements, guild_build, guild_board|guild_skills|仅识别公会左侧导航，不执行任务、不填写留言|仅登记|device|
|guild.board|公会布告栏|guild, guild_tasks, guild_achievements, guild_build, guild_skills|guild_board|仅识别公会左侧导航，不执行任务、不填写留言|仅登记|device|
|guild.close|关闭公会|guild, guild_tasks, guild_achievements, guild_build, guild_skills, guild_board|menu|公会页面右上角关闭按钮，已实测从布告栏返回菜单|仅登记|device|
|menu.daily_play|打开日常玩法|menu|daily_play|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.growth|打开成长|menu|growth|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.commission_board|打开委托|menu|commission_board|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.guild|打开公会|menu|guild|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.book|打开冒险之书|menu|book|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.rank|打开冒险星阶|menu|rank|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.skills|打开技能|menu|skills|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.union|打开联盟|menu|union_settlement, union|打开就可能自动结算联盟币，须事先询问|仅登记|device|
|menu.matrix|打开五阶矩阵|menu|matrix|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.smith|打开铁匠铺|menu|smith|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.gems|打开宝石|menu|gems|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.pets|打开宠物|menu|pets|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.bag|打开背包|menu|bag_expired, bag|核对菜单当前排列及文字，仅查看，不领取或修改|仅登记|device|
|menu.profile|打开个人主页|menu|panel_profile|不点编辑、邀请或互动，不保存角色资料|仅登记|device|
|menu.event|打开活动|menu|panel_event|活动内容和顺序随时间变化，避免购买、报名或领取|仅登记|device|
|menu.shop|打开商店|menu|panel_shop|与礼包和交易所不同，不点商品、赠送或购买|仅登记|device|
|menu.trade|打开交易所|menu|panel_trade|默认购买页只读，禁止下单、出售或修改收藏|仅登记|device|
|bag.cancel_expired|取消口袋栏到期提示|bag_expired|bag|只点蓝色取消，不前往商店|仅登记|device|
|union.ack|关闭自动结算提示|union_settlement|union|已有结算提示且用户明确授权时关闭|仅登记|device|
|smith.close|关闭铁匠铺选择菜单|smith|menu|紫色标题栏，关闭按钮位于弹层内侧|仅登记|device|
|panel.close|关闭当前面板|daily_play, growth, commission_board, book, rank, union, matrix, gems, pets, skills|menu|只在右上关闭图标可见且无弹窗时返回|仅登记|device|
|bag.close|关闭背包|bag|bag_warning, menu|注意可能出现临期提醒|仅登记|device|
|bag.dismiss|关闭物品临期提示|bag_warning|menu|不改提醒设置，不查看或使用物品|仅登记|device|
|menu.close|收起菜单|menu|home, solo, shortcut, grouped|菜单顶栏的关闭图标|仅登记|device|
|menu.gift|礼物|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.diamond_bag|钻石袋|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.hanger|衣架|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.cart|购物车|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.mail|信封|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.bell|铃铛|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.vault|检查会员仓库资格|menu|panel_vault|当前账号仅看到资格提示，未进入仓库。不要重试或购买会员|仅登记|device|
|menu.heat|打开热力增益|menu|panel_heat|不消耗热力之石或金币升级|仅登记|device|
|menu.decor|打开装饰|menu|panel_decor|不点变更、不装备|仅登记|device|
|menu.wardrobe|打开衣橱|menu|panel_wardrobe|加载可能延迟，不重复点击，不分享、不保存搭配|仅登记|device|
|menu.relic|打开圣物|menu|panel_relic|不点增加栏位、升级或连接圣物|仅登记|device|
|menu.craft|打开制作|menu|panel_craft|不要改变筛选、填充材料或提交制作|仅登记|device|
|menu.emblem|打开神秘徽章|menu|panel_emblem|锁图标表示当前样本未开放，不进行成长或催化|仅登记|device|
|menu.core|打开灵核|menu|panel_core|不选装备，不打孔、合成或分解|仅登记|device|
|menu.refine|打开精髓|menu|panel_refine|没有可选饰品时会显示提示，不前往获取|仅登记|device|
|menu.android|打开智能机器人|menu|panel_android|不要修改外观或打开礼物|仅登记|device|
|menu.engraving|打开异面刻印|menu|panel_engraving|不调数量或强化|仅登记|device|
|menu.training|打开角色训练场|menu|panel_training|有待领取奖励时先弹结果窗，背景的 × 不可用，不代领|仅登记|device|
|menu.achievements|打开成就|menu|panel_achievements|不点立即前往、领取奖励或全部领取|仅登记|device|
|menu.house|打开小屋|menu|panel_house|不修改配置、不发送消息、不前往其他地图|仅登记|device|
|menu.quest|打开任务|menu|panel_quest|自动进行会启动任务，铃铛可能修改追踪状态|仅登记|device|
|menu.monsters|打开怪物图鉴|menu|panel_monsters|只查看收集状态，不领奖|仅登记|device|
|menu.forest|打开迷雾森林修炼场|menu|panel_forest|右下角入场可能切换地图，停在说明页|仅登记|device|
|menu.assistant|打开日常助手|menu|daily, panel_assistant|只检查现状，勿触碰勾选框。「开始」才是启动流程，可能涉及多个角色|仅登记|device|
|menu.pack|打开礼包|menu|panel_pack|默认展示内容会变化，不点礼包、首充或购买|仅登记|device|
|menu.exchange|打开兑换所|menu|panel_exchange|点击档位可能消费水晶，停在展示页|仅登记|device|
|menu.membership|打开会员|menu|panel_membership|与会员仓库不同，不前往商店或领取|仅登记|device|
|menu.bond|打开金兰|menu|panel_bond|停在目录，不进入等候室或举办宴会|仅登记|device|
|menu.community|打开社区|menu|panel_community|菜单叫社区，标题叫社交。不得发送、邀请、关注、屏蔽或记录好友资料|仅登记|device|
|menu.plaza|打开社交广场|menu|panel_plaza, panel_plaza_page|不创建、不进入广场，不与社区的好友列表混淆|仅登记|device|
|menu.notice|打开公告|menu|panel_notice|当前样本显示没有已发布的公告，不能据此推断其他时段也为空|仅登记|device|
|menu.schedule|打开日程|menu|calendar, panel_schedule|保留勾选状态。使用纸质日历右上角棕色 ×|仅登记|device|
|menu.guide|打开向导|menu|panel_guide|查看说明不等于挑战领主|仅登记|device|
|menu.library|打开次元图书馆|menu|panel_library|两个书本是不同入口，不推断已达成或已领取|仅登记|device|
|menu.ranking|打开排名|menu|panel_ranking|不搜索或分享玩家信息。不要与冒险星阶混淆|仅登记|device|
|menu.list_gear|设置菜单类别|menu|menu_options|展开全部菜单后左下角，区别于右下角环境设置|仅登记|device|
|menu.help|问号|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.npc|人物图标|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.grid|四方格|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.crest|环形徽章|menu|unknown|仅登记，功能及可用状态待验证|仅登记|visible_only|
|menu.options.quick|设定快速菜单|menu_options|unknown|配置快捷入口，浏览时不修改|仅登记|visible_only|
|menu.options.edit|编辑菜单|menu_options|unknown|编辑当前账号菜单，浏览时不修改|仅登记|visible_only|
|menu.options.reset|恢复默认排列|menu_options|unknown|会改变自定义排列，禁止在采集时执行|仅登记|visible_only|
|menu.options.group|菜单编组|menu_options|unknown|默认关闭，开启后显示分组。已开启时不要重复切换|仅登记|visible_only|

## 右侧菜单

主界面右上角末位三横线为全部菜单。快捷按钮和收藏由各账号自定义。分区、图标和 point 仅为采样记录。滚动或切换账号后重新观察 visible_controls，上下箭头仅作提示。遮挡时逐层核对并关闭最上层的 ×，返回主界面后再展开。 菜单编组默认关闭（用户说明），本次实机样本已开启。菜单类别设置位于左下角，开启编组后可按下表查看。不同账号的分区内容可能变化。

|编组|数量|本次账号显示的入口|
|---|---|---|
|收藏|13|个人主页、日常玩法、活动、成长、委托、商店、公会、铁匠铺、宝石、宠物、交易所、冒险之书、冒险星阶|
|角色|8|技能、联盟、五阶矩阵、会员仓库、热力增益、装饰、衣橱、圣物|
|装备|6|制作、神秘徽章、灵核、精髓、智能机器人、异面刻印|
|玩法|7|角色训练场、成就、小屋、任务、怪物图鉴、迷雾森林修炼场、日常助手|
|商店|3|礼包、兑换所、会员|
|社区|3|金兰、社区、社交广场|
|信息|5|公告、日程、向导、次元图书馆、排名|

|样本分区|图标或名称|标识|位置|
|---|---|---|---|
|顶栏|礼物|menu.gift|固定|
|顶栏|钻石袋|menu.diamond_bag|固定|
|顶栏|衣架|menu.hanger|固定|
|顶栏|购物车|menu.cart|固定|
|顶栏|信封|menu.mail|固定|
|顶栏|背包|menu.bag|固定|
|顶栏|铃铛|menu.bell|固定|
|顶栏|关闭|menu.close|固定|
|收藏|个人主页|menu.profile|随列表滚动|
|收藏|日常玩法|menu.daily_play|随列表滚动|
|收藏|活动|menu.event|随列表滚动|
|收藏|成长|menu.growth|随列表滚动|
|收藏|委托|menu.commission_board|随列表滚动|
|收藏|商店|menu.shop|随列表滚动|
|收藏|公会|menu.guild|随列表滚动|
|收藏|铁匠铺|menu.smith|随列表滚动|
|收藏|宝石|menu.gems|随列表滚动|
|收藏|宠物|menu.pets|随列表滚动|
|收藏|交易所|menu.trade|随列表滚动|
|收藏|冒险之书|menu.book|随列表滚动|
|收藏|冒险星阶|menu.rank|随列表滚动|
|角色|技能|menu.skills|随列表滚动|
|角色|联盟|menu.union|随列表滚动|
|角色|五阶矩阵|menu.matrix|随列表滚动|
|角色|会员仓库|menu.vault|随列表滚动|
|角色|热力增益|menu.heat|随列表滚动|
|角色|装饰|menu.decor|随列表滚动|
|角色|衣橱|menu.wardrobe|随列表滚动|
|角色|圣物|menu.relic|随列表滚动|
|装备|制作|menu.craft|随列表滚动|
|装备|神秘徽章|menu.emblem|随列表滚动|
|装备|灵核|menu.core|随列表滚动|
|装备|精髓|menu.refine|随列表滚动|
|装备|智能机器人|menu.android|随列表滚动|
|装备|异面刻印|menu.engraving|随列表滚动|
|玩法|角色训练场|menu.training|随列表滚动|
|玩法|成就|menu.achievements|随列表滚动|
|玩法|小屋|menu.house|随列表滚动|
|玩法|任务|menu.quest|随列表滚动|
|玩法|怪物图鉴|menu.monsters|随列表滚动|
|玩法|迷雾森林修炼场|menu.forest|随列表滚动|
|玩法|日常助手|menu.assistant|随列表滚动|
|商店|礼包|menu.pack|随列表滚动|
|商店|兑换所|menu.exchange|随列表滚动|
|商店|会员|menu.membership|随列表滚动|
|社区|金兰|menu.bond|随列表滚动|
|社区|社区|menu.community|随列表滚动|
|社区|社交广场|menu.plaza|随列表滚动|
|信息|公告|menu.notice|随列表滚动|
|信息|日程|menu.schedule|随列表滚动|
|信息|向导|menu.guide|随列表滚动|
|信息|次元图书馆|menu.library|随列表滚动|
|信息|排名|menu.ranking|随列表滚动|
|底栏|设置菜单类别|menu.list_gear|固定|
|底栏|问号|menu.help|固定|
|底栏|人物图标|menu.npc|固定|
|底栏|四方格|menu.grid|固定|
|底栏|环形徽章|menu.crest|固定|
|底栏|环境设置|settings.open|固定|
|菜单类别设置|设定快速菜单|menu.options.quick|固定|
|菜单类别设置|编辑菜单|menu.options.edit|固定|
|菜单类别设置|恢复默认排列|menu.options.reset|固定|
|菜单类别设置|菜单编组|menu.options.group|固定|

## 页面

- home · 角色主界面
- team · 组队面板待核对
- grouped · 已组队
- solo · 未组队
- shortcut · 日常快捷栏
- daily · 日常设置面板
- start_multi · 编辑表启动确认
- start_single · 单项启动确认
- progress · 日常执行中
- commission · 委托
- completed · 日常全部完成
- menu · 右侧菜单
- settings · 环境设置
- exit_confirm · 退出确认
- login · 游戏登录
- server · 选服
- privacy · 协议
- calendar · 活动日历
- battle_report · 战斗报告
- offer · 活动弹窗
- unknown · 未知画面
- unsupported · 尺寸不支持
- protected · 受保护页面
- team_create · 创建队伍选项
- team_review · 队长接受组队已选中
- team_exit · 退出队伍确认
- guild · 公会主页
- guild_tasks · 公会任务
- guild_skills · 公会技能
- guild_build · 公会建筑
- guild_board · 公会布告栏
- guild_achievements · 公会成就
- union_settlement · 获得联盟币提示
- daily_play · 日常玩法
- growth · 成长
- commission_board · 委托
- book · 冒险之书
- rank · 冒险星阶
- skills · 技能
- union · 联盟
- matrix · 五阶矩阵
- smith · 铁匠铺
- gems · 宝石
- pets · 宠物
- bag · 背包
- bag_expired · 口袋栏到期说明
- bag_warning · 背包物品临期提示
- menu_options · 菜单类别设置
- panel_pack · 礼包
- panel_exchange · 兑换所
- panel_membership · 会员
- panel_bond · 金兰
- panel_community · 社交
- panel_plaza · 社交广场介绍
- panel_notice · 公告
- panel_schedule · 日程管理
- panel_guide · 向导
- panel_library · 次元图书馆
- panel_ranking · 排名
- panel_training · 角色训练场 · 高效自动战斗结果
- panel_achievements · 成就
- panel_quest · 任务
- panel_monsters · 怪物图鉴
- panel_assistant · 日常助手
- panel_craft · 制作
- panel_emblem · 神秘徽章
- panel_core · 灵核
- panel_refine · 精髓
- panel_android · 智能机器人
- panel_engraving · 装备异面刻印
- panel_house · 小屋
- panel_forest · 迷雾森林修炼场
- panel_heat · 热力增益
- panel_decor · 装饰
- panel_wardrobe · 衣橱
- panel_relic · 圣物
- panel_profile · 个人主页
- panel_event · 活动
- panel_shop · 商店
- panel_trade · 交易所
- panel_vault · 菜单内会员资格提示
- panel_plaza_page · 社交广场列表
