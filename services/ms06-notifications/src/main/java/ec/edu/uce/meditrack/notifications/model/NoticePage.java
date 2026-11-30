package ec.edu.uce.meditrack.notifications.model;

import java.util.List;

/**
 * One page of an inbox, newest notices first.
 *
 * @param notices notices of the page
 * @param nextCursor value to ask for the following page; {@code null} on the last one
 */
public record NoticePage(List<Notice> notices, String nextCursor) {

    public NoticePage {
        notices = List.copyOf(notices);
    }
}
