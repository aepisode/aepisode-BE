package org.sopt.aepisode.global.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<BaseResponse<Void>> handleBusinessException(
		BusinessException exception,
		HttpServletRequest request
	) {
		log.warn(
			"Business exception: code={} {} {}",
			exception.getErrorCode().getCode(),
			request.getMethod(),
			request.getRequestURI()
		);
		return failure(exception.getErrorCode());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<BaseResponse<Void>> handleMethodArgumentNotValidException(
		MethodArgumentNotValidException exception,
		HttpServletRequest request
	) {
		logClientValidationFailure(request);
		String errorMessage = firstValidationMessage(
			exception.getBindingResult().getAllErrors().stream()
		);
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<BaseResponse<Void>> handleMethodValidation(
		HandlerMethodValidationException exception,
		HttpServletRequest request
	) {
		if (exception.isForReturnValue()) {
			logUnexpectedException(exception, request);
			return failure(CommonErrorCode.INTERNAL_SERVER_ERROR);
		}

		logClientValidationFailure(request);
		String errorMessage = firstValidationMessage(
			exception.getParameterValidationResults().stream()
				.flatMap(result -> result.getResolvableErrors().stream())
		);
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<BaseResponse<Void>> handleMethodArgumentTypeMismatchException(
		MethodArgumentTypeMismatchException exception,
		HttpServletRequest request
	) {
		logClientValidationFailure(request);
		String errorMessage = "요청 값의 형식이 올바르지 않습니다. (" + exception.getName() + ")";
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<BaseResponse<Void>> handleMissingServletRequestParameterException(
		MissingServletRequestParameterException exception,
		HttpServletRequest request
	) {
		logClientValidationFailure(request);
		String errorMessage = "필수 요청 파라미터가 누락되었습니다. ("
			+ exception.getParameterName()
			+ ")";
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<BaseResponse<Void>> handleHttpMessageNotReadableException(
		HttpMessageNotReadableException exception,
		HttpServletRequest request
	) {
		logClientValidationFailure(request);
		return failure(CommonErrorCode.INVALID_INPUT, "요청 본문의 형식이 올바르지 않습니다.");
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<BaseResponse<Void>> handleUnexpectedException(
		Exception exception,
		HttpServletRequest request
	) {
		logUnexpectedException(exception, request);
		return failure(CommonErrorCode.INTERNAL_SERVER_ERROR);
	}

	private ResponseEntity<BaseResponse<Void>> failure(ErrorCode errorCode) {
		return ResponseEntity
			.status(errorCode.getHttpStatus())
			.body(BaseResponse.failure(errorCode));
	}

	private ResponseEntity<BaseResponse<Void>> failure(ErrorCode errorCode, String errorMessage) {
		return ResponseEntity
			.status(errorCode.getHttpStatus())
			.body(BaseResponse.failure(errorCode, errorMessage));
	}

	private String firstValidationMessage(Stream<? extends MessageSourceResolvable> errors) {
		return errors
			.map(MessageSourceResolvable::getDefaultMessage)
			.filter(Objects::nonNull)
			.findFirst()
			.orElse(CommonErrorCode.INVALID_INPUT.getMessage());
	}

	private void logClientValidationFailure(HttpServletRequest request) {
		log.warn("Client request validation failed: {} {}", request.getMethod(), request.getRequestURI());
	}

	private void logUnexpectedException(Exception exception, HttpServletRequest request) {
		log.error(
			"Unexpected server error: {} {} ({})",
			request.getMethod(),
			request.getRequestURI(),
			exception.getClass().getSimpleName()
		);
	}
}
