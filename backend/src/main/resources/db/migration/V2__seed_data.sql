
INSERT INTO gcw_years(year,annual_theme,status) VALUES
(2026,'定好年目标，过好小日子','active'),
(2027,'定好年目标，过好小日子','active')
ON DUPLICATE KEY UPDATE annual_theme=VALUES(annual_theme);

INSERT INTO gcw_member_groups(group_no,name) VALUES
(1,'一组'),(2,'二组'),(3,'三组')
ON DUPLICATE KEY UPDATE name=VALUES(name);

INSERT INTO gcw_month_themes(year,month,title,eyebrow,description,published) VALUES
(2027,1,'年度计划训练营','1月 · 年度计划月','从年度目标出发，建立自己的节奏。',1)
ON DUPLICATE KEY UPDATE title=VALUES(title),eyebrow=VALUES(eyebrow),description=VALUES(description),published=VALUES(published);

INSERT INTO gcw_courses(year,month,title,description,assignment,video_url,sort_order,published,published_at) VALUES
(2027,1,'年度目标诊断','完成本节学习，记录你的真实思考与行动。','写下你今年最想改变的一件事，并说明为什么。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',0,1,NOW(3)),
(2027,1,'五年后的信','给五年后的自己写一封信。','写下五年后的一个普通日子，你在做什么。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',1,1,NOW(3)),
(2027,1,'年度目标九宫格','用九宫格把年度愿景落到生活各处。','填写九宫格中至少一格。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',2,1,NOW(3)),
(2027,1,'拆解年度项目','把目标拆成可以开始的最小项目。','写出一个项目的下一步行动。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',3,1,NOW(3)),
(2027,1,'建立习惯清单','从一件小事开始，允许重启。','选一个今天就能做到的小习惯。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',4,1,NOW(3)),
(2027,1,'设计理想一天','把时间留给真正重要的事。','描述你理想一天的一个片段。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',5,1,NOW(3)),
(2027,1,'写下真我宣言','用自己的话，给这一年一个方向。','写下一句想对自己说的话。','https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4',6,1,NOW(3));

INSERT INTO gcw_assignment_templates(course_id,title,prompt,sort_order)
SELECT c.id, CONCAT(c.title,' · 作业'), '记录本节课的真实思考与行动。', c.sort_order
FROM gcw_courses c
WHERE c.year=2027 AND c.month=1
  AND NOT EXISTS (SELECT 1 FROM gcw_assignment_templates t WHERE t.course_id=c.id);

INSERT INTO gcw_review_questions(question_text,sort_order) VALUES
('这一周，有哪些事情值得记住？',0),
('我为真正重要的目标做了什么？',1),
('这一周，我对自己有什么新的认识？',2),
('下一周，我愿意做的一个最小行动是什么？',3);

INSERT INTO gcw_growth_rules(kind,points,daily_cap,enabled,description) VALUES
('course',5,0,1,'完成一节课程'),
('work',10,0,1,'提交课程作业'),
('question',3,1,1,'提出一个真实困惑'),
('good',5,1,1,'分享一次报喜'),
('reply',2,3,1,'给伙伴送出鼓励'),
('review',20,0,1,'完成本周复盘'),
('restart',0,0,1,'重新开始（徽章判定）'),
('letter',0,0,1,'五年后的信（徽章判定）'),
('goals',0,0,1,'年度目标九宫格（徽章判定）'),
('vision',0,0,1,'愿景图（徽章判定）')
ON DUPLICATE KEY UPDATE points=VALUES(points),daily_cap=VALUES(daily_cap),enabled=VALUES(enabled),description=VALUES(description);

INSERT INTO gcw_badges(`key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled) VALUES
('first','第一步','首次提交课程作业','clip',0,'work_count',1,0,1),
('dream','心中有梦','写下五年后的信','mail',0,'archive_letter',1,1,1),
('direction','我有方向','保存年度目标九宫格','grid',0,'archive_goals',1,2,1),
('learn','学有所获','完成三节课程','book',0,'course_count',3,3,1),
('review','看见自己','首次保存周复盘','pen',0,'review_count',1,4,1),
('good','好事发生','首次分享报喜','spark',0,'good_count',1,5,1),
('restart','再次出发','暂停之后，愿意重新开始','home',1,'restart_count',1,6,1),
('warm','微光使者','给三位不同伙伴的动态送出鼓励','heart',1,'reply_distinct',3,7,1),
('surprise','不期而遇','累计记录三次报喜','spark',1,'good_count',3,8,1)
ON DUPLICATE KEY UPDATE name=VALUES(name),description=VALUES(description),hidden=VALUES(hidden),condition_kind=VALUES(condition_kind),condition_value=VALUES(condition_value),sort_order=VALUES(sort_order),enabled=VALUES(enabled);

INSERT INTO gcw_tags(`key`,label,category,sort_order,enabled,official,note) VALUES
('all','全部','广场分类',0,1,0,'用于筛选全部动态，不参与发布'),
('goodnews','我要报喜','广场分类',1,1,0,'从「我要报喜」入口发布时自动带上'),
('assignment','作业打卡','广场分类',2,1,0,'从课程学习单元提交公开作业时自动带上'),
('goals','年度目标','广场分类',3,1,0,'年度目标公开动态'),
('review','周复盘','广场分类',4,1,0,'周复盘公开时自动带上'),
('featured','精选','广场分类',5,1,0,'后台设置精选后进入此分类'),
('post','随手记','动态标签',10,1,0,'发布动态默认标签'),
('restart','温柔重启','动态标签',11,1,0,'重启入口发布'),
('official','强哥思考笔记','官方标签',20,1,1,'官方团队动态使用')
ON DUPLICATE KEY UPDATE label=VALUES(label),category=VALUES(category),sort_order=VALUES(sort_order),enabled=VALUES(enabled),official=VALUES(official),note=VALUES(note);

INSERT INTO gcw_app_config(`key`,value) VALUES
('categories', JSON_ARRAY('全部','我要报喜','作业打卡','年度目标','周复盘','精选')),
('coach', JSON_QUOTE('服务记录及正式链接待成长会配置。')),
('group', JSON_QUOTE('目标小组服务暂缓，分组仅在后台用于作业筛选。')),
('contactMode', JSON_QUOTE('phone')),
('businessYearStart', JSON_QUOTE('01-01')),
('yearStartMonth', JSON_QUOTE('1'))
ON DUPLICATE KEY UPDATE value=VALUES(value);

INSERT INTO gcw_announcements(title,body,audience,published,published_at) VALUES
('本周成长答疑开放提问','欢迎提交本周的成长困惑，助教会统一回应。','all',1,NOW(3));

INSERT INTO gcw_role_permissions(role,perm_key,enabled) VALUES
('admin','manage_members',1),
('admin','manage_invites',1),
('admin','manage_courses',1),
('admin','view_course_stats',1),
('admin','view_member_list',1),
('admin','view_private_posts',1),
('admin','comment_assignment',1),
('admin','feature_post',1),
('admin','pin_post',1),
('admin','moderate_post',1),
('admin','manage_tags',1),
('admin','publish_announcement',1),
('admin','manage_questions',1),
('admin','manage_feedback',1),
('admin','manage_rules',1),
('admin','manage_review_template',1),
('admin','manage_roles',1),
('admin','export_backup',1),
('admin','view_logs',1),
('admin','publish_team_post',1),
('admin','manage_years',1),
('admin','rebind_identity',1),
('admin','export_csv',1),
('operator','manage_members',1),
('operator','manage_invites',1),
('operator','manage_courses',1),
('operator','view_course_stats',1),
('operator','view_member_list',1),
('operator','view_private_posts',1),
('operator','comment_assignment',1),
('operator','feature_post',1),
('operator','pin_post',1),
('operator','moderate_post',1),
('operator','manage_tags',0),
('operator','publish_announcement',1),
('operator','manage_questions',1),
('operator','manage_feedback',1),
('operator','manage_rules',0),
('operator','manage_review_template',1),
('operator','manage_roles',0),
('operator','export_backup',0),
('operator','view_logs',1),
('operator','publish_team_post',0),
('operator','manage_years',1),
('operator','rebind_identity',1),
('operator','export_csv',1),
('assistant','manage_members',0),
('assistant','manage_invites',0),
('assistant','manage_courses',0),
('assistant','view_course_stats',1),
('assistant','view_member_list',1),
('assistant','view_private_posts',1),
('assistant','comment_assignment',1),
('assistant','feature_post',0),
('assistant','pin_post',0),
('assistant','moderate_post',0),
('assistant','manage_tags',0),
('assistant','publish_announcement',0),
('assistant','manage_questions',1),
('assistant','manage_feedback',0),
('assistant','manage_rules',0),
('assistant','manage_review_template',0),
('assistant','manage_roles',0),
('assistant','export_backup',0),
('assistant','view_logs',0),
('assistant','publish_team_post',0),
('assistant','manage_years',0),
('assistant','rebind_identity',0),
('assistant','export_csv',0),
('member','manage_members',0),
('member','manage_invites',0),
('member','manage_courses',0),
('member','view_course_stats',0),
('member','view_member_list',0),
('member','view_private_posts',0),
('member','comment_assignment',0),
('member','feature_post',0),
('member','pin_post',0),
('member','moderate_post',0),
('member','manage_tags',0),
('member','publish_announcement',0),
('member','manage_questions',0),
('member','manage_feedback',0),
('member','manage_rules',0),
('member','manage_review_template',0),
('member','manage_roles',0),
('member','export_backup',0),
('member','view_logs',0),
('member','publish_team_post',0),
('member','manage_years',0),
('member','rebind_identity',0),
('member','export_csv',0)
ON DUPLICATE KEY UPDATE enabled=VALUES(enabled);
