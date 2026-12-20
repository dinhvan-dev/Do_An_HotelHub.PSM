package com.hotelhub.report.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.report.dto.response.DailyRevenueResponse;
import com.hotelhub.report.dto.response.RevenueMetricsResponse;
import com.hotelhub.report.dto.response.RoomTypeRevenueResponse;
import com.hotelhub.report.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    /**
     * Báo cáo tổng quan KPI doanh thu, ADR, RevPAR, công suất phòng (Overview Metrics).
     * Endpoint: GET /api/v1/reports/revenue
     */
    @GetMapping("/revenue")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'ACCOUNTANT')")
    public ApiResponse<RevenueMetricsResponse> getOverviewMetrics(
            @RequestParam(defaultValue = "30") int days
    ) {
        return ApiResponse.success("Lấy báo cáo tổng quan KPI thành công",
                reportService.getOverviewMetrics(days));
    }

    /**
     * Báo cáo chuỗi thời gian theo ngày: công suất phòng & doanh thu từng ngày.
     * Endpoint: GET /api/v1/reports/occupancy
     */
    @GetMapping("/occupancy")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'ACCOUNTANT')")
    public ApiResponse<List<DailyRevenueResponse>> getOccupancyReport(
            @RequestParam(defaultValue = "7") int days
    ) {
        return ApiResponse.success("Lấy báo cáo công suất phòng theo ngày thành công",
                reportService.getDailyReport(days));
    }

    /**
     * Báo cáo phân bổ doanh thu theo từng hạng phòng (Room Type Breakdown).
     * Endpoint: GET /api/v1/reports/revenue-by-room-type
     */
    @GetMapping("/revenue-by-room-type")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'ACCOUNTANT')")
    public ApiResponse<List<RoomTypeRevenueResponse>> getRevenueByRoomType(
            @RequestParam(defaultValue = "30") int days) {
        return ApiResponse.success("Lấy phân bổ doanh thu theo hạng phòng thành công",
                reportService.getRevenueByRoomType(days));
    }
}
