pub(super) fn should_skip(action: &str, expected: Option<u64>, current: Option<u64>) -> bool {
    action == "advance" && expected.is_some() && expected == current
}

pub(super) fn can_adopt(current: Option<u64>, prepared: u64) -> bool {
    current == Some(prepared)
}

pub(super) fn terminal_state(
    event: Option<&'static str>,
    changed_entry: bool,
    entry_failed: bool,
) -> Option<&'static str> {
    // A seek failure leaves the original entry playing. Only a confirmed
    // Finished event may advance the UI, even if the output already moved on.
    event.or((changed_entry && entry_failed).then_some("failed"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn natural_end_never_sends_a_second_skip() {
        assert!(!should_skip("follow", Some(11), Some(11)));
        assert!(!should_skip("advance", Some(11), Some(12)));
        assert!(should_skip("advance", Some(11), Some(11)));
    }

    #[test]
    fn only_the_expected_preload_can_be_adopted() {
        assert!(can_adopt(Some(12), 12));
        assert!(!can_adopt(Some(13), 12));
        assert!(!can_adopt(None, 12));
    }

    #[test]
    fn failed_seek_keeps_the_active_track() {
        assert_eq!(terminal_state(None, false, true), None);
    }

    #[test]
    fn promotion_after_failure_does_not_advance_android_queue() {
        assert_eq!(terminal_state(None, true, true), Some("failed"));
    }

    #[test]
    fn promotion_before_event_waits_for_confirmation() {
        assert_eq!(terminal_state(None, true, false), None);
        assert_eq!(
            terminal_state(Some("finished"), true, false),
            Some("finished")
        );
    }

    #[test]
    fn normal_end_without_preload_advances() {
        assert_eq!(
            terminal_state(Some("finished"), false, false),
            Some("finished")
        );
    }
}
