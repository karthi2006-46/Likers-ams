package com.likers.ams.workreport.api;

/** Result of a synchronous work report email send; never contains report content. */
public record WorkReportSendResponse(String status, String warning) {
    public static WorkReportSendResponse sent() {
        return new WorkReportSendResponse("SENT", null);
    }

    public static WorkReportSendResponse sentWithWarning(String warning) {
        return new WorkReportSendResponse("SENT", warning);
    }
}
