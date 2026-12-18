package com.likers.ams.attendance;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleManagementService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class AttendanceAutoCloseJobTest {
    @Mock private AttendanceSessionRepository attendanceSessionRepository;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private ScheduleManagementService scheduleManagementService;
    @Mock private NotificationService notificationService;

    @Test
    void warnsThatAutoCloseConflictsWithTheAttendancePolicy() {
        Logger logger = (Logger) LoggerFactory.getLogger(AttendanceAutoCloseJob.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            new AttendanceAutoCloseJob(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    scheduleManagementService,
                    notificationService
            );
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list)
                .anySatisfy(event -> assertThat(event.getFormattedMessage())
                        .contains("Policy v1.1")
                        .contains("INCOMPLETE"));
    }
}
