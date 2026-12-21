package com.myassistant.agent

/** A switch on the Skills screen. Turning it off hides its tools from the AI and blocks them in the app. */
data class Skill(val id: String, val title: String, val tools: Set<String>)

object SkillCatalog {
    val all = listOf(
        Skill("places", "Nearby places, map and location", setOf("nearby_places", "where_am_i", "show_map")),
        Skill("planner", "Planner for big jobs (task plan)", setOf("task_plan")),
        Skill("apps", "Open apps and links, YouTube", setOf("open_app", "open_url", "youtube_search")),
        Skill("calls", "Contacts and calls (SIM, WhatsApp)", setOf("search_contact", "phone_call", "whatsapp_call", "end_call", "answer_call", "speaker_on")),
        Skill("sms", "SMS bhejna", setOf("send_sms")),
        Skill("chat", "Chat messages and profiles (WhatsApp, Telegram, Instagram...)", setOf("send_message", "message_contact", "open_profile")),
        Skill("screen", "Screen control (padhna, tap, type)", setOf("read_screen", "click", "tap_text", "long_press", "type_text", "press_enter", "scroll", "swipe", "back", "home", "wait_for_text", "scroll_screen", "play_screen_video", "app_action")),
        Skill("memory", "Yaaddasht (remember, recall, forget)", setOf("remember", "recall", "forget")),
        Skill("macros", "Macros (ek phrase, kai kaam)", setOf("save_macro", "delete_macro", "list_macros")),
        Skill("daily", "Lists, expenses and phone status", setOf("add_list_item", "show_list", "remove_list_item", "add_expense", "expense_summary", "phone_status", "play_song", "edit_image", "expense_report", "backup_data", "udhaar_add", "udhaar_list", "save_date", "upcoming_dates", "undo_expense", "clear_list", "stopwatch", "water_log", "habit_done", "diary_add", "diary_read", "monthly_budget", "split_bill", "emi_calculator", "days_until", "pick_one", "ring_phone", "copy_text", "share_text")),
        Skill("smart", "Calculator, money, study and daily helpers", setOf("calculate", "convert_unit", "gst_calculate", "sip_calculate", "trip_cost", "age_calculate", "number_words", "world_time", "make_password", "save_parking", "find_parking", "add_bill", "list_bills", "bill_paid", "remove_bill", "savings_goal", "attendance", "focus_session")),
        Skill("more", "Study, home and SOS helpers", setOf("discount_calculate", "fd_interest", "marks_percentage", "milk_diary", "timetable", "flashcard", "thing_place", "last_done", "warranty", "torch_sos", "delete_saved")),
        Skill("extras", "Today summary, search, backup and emergency SMS", setOf("today_summary", "find_saved", "backup_helpers", "set_emergency_contact", "emergency_message", "feature_help")),
        Skill("games", "Games and fun", setOf("guess_game", "rock_paper", "maths_quiz", "riddle", "truth_or_dare", "tambola", "make_teams", "scoreboard", "motivation", "tongue_twister")),
        Skill("life", "Mind and Life helpers (mood, worry box, habits, wishlist...)", setOf("life_mood", "life_energy", "life_worry", "life_gratitude", "life_sleep", "life_wish", "life_person", "life_subscription", "life_win", "life_habit", "life_safe_spend")),
        Skill("alarms", "Alarms and timers", setOf("set_alarm", "set_timer")),
        Skill("reminders", "Reminders", setOf("create_reminder", "list_reminders", "cancel_reminder")),
        Skill("calendar", "Calendar events", setOf("add_calendar_event", "read_calendar")),
        Skill("notifications", "Notifications padhna", setOf("read_notifications")),
        Skill("toggles", "Phone settings and music control", setOf("toggle_setting", "media_control")),
        Skill("playstore", "Install apps from Play Store (screen control must be on)", setOf("play_store_install", "wait_until_installed"))
    )

    fun disabledTools(disabledSkills: Set<String>): Set<String> =
        all.filter { it.id in disabledSkills }.flatMapTo(mutableSetOf()) { it.tools }
}
