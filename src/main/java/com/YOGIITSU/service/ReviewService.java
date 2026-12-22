package com.YOGIITSU.service;

import com.YOGIITSU.dto.RequestDto.ReviewCreateRequestDto;
import com.YOGIITSU.dto.ResponseDto.PaginationInfo;
import com.YOGIITSU.dto.ResponseDto.ReviewPageResponseDto;
import com.YOGIITSU.dto.ResponseDto.ReviewResponseDto;
import com.YOGIITSU.entity.Review;
import com.YOGIITSU.exception.resource.ReviewNotFoundException;
import com.YOGIITSU.repository.ReviewRepository;
import com.YOGIITSU.exception.auth.TooManyRequestsException;
import com.YOGIITSU.security.AttemptLimiter;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ReviewService {

	// 비로그인 등록을 허용하므로 서버 전체 기준으로 등록 횟수를 제한한다.
	private static final String CREATE_LIMIT_KEY = "review:create";
	private static final int CREATE_MAX_PER_HOUR = 30;

	private final ReviewRepository reviewRepository;
	private final AttemptLimiter attemptLimiter;

	public List<ReviewResponseDto> getAllReviews() {

		return reviewRepository.findAllByOrderByCreatedAtDesc().stream()
			.map(ReviewResponseDto::from)
			.collect(Collectors.toList());
	}

	public ReviewPageResponseDto getReviewsWithPagination(int page, int limit) {
		Pageable pageable = PageRequest.of(page - 1, limit);
		Page<Review> reviewPage = reviewRepository.findAllByOrderByCreatedAtDesc(pageable);

		List<ReviewResponseDto> reviews = reviewPage.getContent().stream()
			.map(ReviewResponseDto::from)
			.collect(Collectors.toList());

		PaginationInfo pagination = PaginationInfo.builder()
			.page(page)
			.totalPages(reviewPage.getTotalPages())
			.totalCount(reviewPage.getTotalElements())
			.limit(limit)
			.build();

		return ReviewPageResponseDto.builder()
			.reviews(reviews)
			.pagination(pagination)
			.build();
	}

	@Transactional
	public ReviewResponseDto createReview(ReviewCreateRequestDto request) {
		if (attemptLimiter.isLimited(CREATE_LIMIT_KEY, CREATE_MAX_PER_HOUR, Duration.ofHours(1))) {
			throw new TooManyRequestsException("리뷰 등록 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
		}
		attemptLimiter.record(CREATE_LIMIT_KEY);

		Review review = request.toEntity();
		Review savedReview = reviewRepository.save(review);

		return ReviewResponseDto.from(savedReview);
	}

	@Transactional
	public void deleteReview(Long id) {

		Review review = reviewRepository.findById(id)
			.orElseThrow(() -> new ReviewNotFoundException(id));

		reviewRepository.delete(review);
	}
}

