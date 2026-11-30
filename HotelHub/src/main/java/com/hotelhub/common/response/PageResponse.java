package com.hotelhub.common.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Page;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Cấu trúc phân trang chuẩn cho toàn bộ hệ thống HotelHub PMS.
 *
 * @param <T> Kiểu dữ liệu của các phần tử trong danh sách (thường là DTO)
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageResponse<T> {

    /**
     * Danh sách dữ liệu của trang hiện tại
     */
    private List<T> items;

    /**
     * Số trang hiện tại (Tính từ 1 để thân thiện với giao diện người dùng)
     */
    private int pageNo;

    /**
     * Số lượng phần tử tối đa trên một trang
     */
    private int pageSize;

    /**
     * Tổng số lượng bản ghi trên toàn bộ hệ thống
     */
    private long totalElements;

    /**
     * Tổng số trang
     */
    private int totalPages;

    /**
     * Có phải trang đầu tiên không (giúp Frontend dễ disable nút Previous)
     */
    private boolean isFirst;

    /**
     * Có phải trang cuối cùng không (giúp Frontend dễ disable nút Next)
     */
    private boolean isLast;

    /**
     * Còn trang kế tiếp hay không
     */
    private boolean hasNext;

    // =========================================================================
    // FACTORY METHODS TIỆN ÍCH
    // =========================================================================

    /**
     * 1. Chuyển đổi trực tiếp từ Page<T> của Spring Data JPA
     * Áp dụng khi dữ liệu trong Page đã là DTO sẵn.
     */
    public static <T> PageResponse<T> from(Page<T> page) {
        return PageResponse.<T>builder()
                .items(new java.util.ArrayList<>(page.getContent()))
                .pageNo(page.getNumber() + 1) // Chuyển 0-indexed sang 1-indexed
                .pageSize(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .isFirst(page.isFirst())
                .isLast(page.isLast())
                .hasNext(page.hasNext())
                .build();
    }

    /**
     * 2. Chuyển đổi từ Page<E> (Entity) sang PageResponse<D> (DTO) thông qua Mapper
     * Đây là hàm cực kỳ tiện lợi, giảm thiểu code chuyển đổi thủ công trong Service.
     */
    public static <E, D> PageResponse<D> from(Page<E> page, Function<E, D> mapper) {
        List<D> dtoList = page.getContent()
                .stream()
                .map(mapper)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));

        return PageResponse.<D>builder()
                .items(dtoList)
                .pageNo(page.getNumber() + 1)
                .pageSize(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .isFirst(page.isFirst())
                .isLast(page.isLast())
                .hasNext(page.hasNext())
                .build();
    }

    /**
     * 3. Tạo một trang rỗng (dùng khi không tìm thấy dữ liệu hoặc điều kiện đầu vào không hợp lệ)
     */
    public static <T> PageResponse<T> empty(int pageSize) {
        return PageResponse.<T>builder()
                .items(new java.util.ArrayList<>())
                .pageNo(1)
                .pageSize(pageSize)
                .totalElements(0)
                .totalPages(0)
                .isFirst(true)
                .isLast(true)
                .hasNext(false)
                .build();
    }
}