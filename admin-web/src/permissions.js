export const pagePermissions={
  '/public-contents':['manage_public_content'],
  '/members':['view_member_list','manage_members'], '/invites':['manage_invites'],
  '/courses':['manage_courses'], '/templates':['manage_courses'], '/posts':['view_private_posts','comment_assignment','moderate_post'],
  '/questions':['manage_questions'], '/review-questions':['manage_review_template'], '/stats':['view_course_stats'],
  '/community':['moderate_post','publish_team_post'], '/notices':['publish_announcement'],
  '/coach':['manage_years'], '/group':['manage_years'], '/feedback':['manage_feedback'],
  '/system':['export_backup'], '/years':['manage_years'], '/tags':['manage_tags'], '/appearance':['manage_appearance'],
  '/permissions':['manage_roles'], '/staff-accounts':['manage_roles'], '/rules':['manage_rules'], '/badges':['manage_rules'], '/logs':['view_logs']
};
export function can(state,key) { return state?.role==='admin'||!!state?.enums?.permissions?.mine?.[key]; }
export function canVisit(state,path) { return path==='/'||!!state&&(pagePermissions[path]||[]).some(key=>can(state,key)); }
