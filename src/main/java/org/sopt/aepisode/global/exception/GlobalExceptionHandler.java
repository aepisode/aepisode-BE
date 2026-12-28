package org.sopt.aepisode.global.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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
		ErrorCode errorCode = exception.getErrorCode();
		if (errorCode.getHttpStatus() == HttpStatus.UNAUTHORIZED) {
			HttpHeaders headers = new HttpHeaders();
			headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
			return failure(errorCode, headers);
		}
		return failure(errorCode);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<BaseResponse<Void>> handleMethodArgumentNotValidException(
		MethodArgumentNotValidException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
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

		logClientRequestFailure(request);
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
		logClientRequestFailure(request);
		String errorMessage = "요청 값의 형식이 올바르지 않습니다. (" + exception.getName() + ")";
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<BaseResponse<Void>> handleMissingServletRequestParameterException(
		MissingServletRequestParameterException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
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
		logClientRequestFailure(request);
		return failure(CommonErrorCode.INVALID_INPUT, "요청 본문의 형식이 올바르지 않습니다.");
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<BaseResponse<Void>> handleNoResourceFoundException(
		NoResourceFoundException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
		return failure(CommonErrorCode.NOT_FOUND_END_POINT);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<BaseResponse<Void>> handleMethodNotSupportedException(
		HttpRequestMethodNotSupportedException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
		return failure(CommonErrorCode.METHOD_NOT_ALLOWED, exception.getHeaders());
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ResponseEntity<BaseResponse<Void>> handleMediaTypeNotSupportedException(
		HttpMediaTypeNotSupportedException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
		return failure(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, exception.getHeaders());
	}

	@ExceptionHandler(ServletRequestBindingException.class)
	public ResponseEntity<BaseResponse<Void>> handleServletRequestBindingException(
		ServletRequestBindingException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
		return failure(CommonErrorCode.INVALID_INPUT, "필수 요청 값이 누락되었습니다.");
	}

	@ExceptionHandler(MissingServletRequestPartException.class)
	public ResponseEntity<BaseResponse<Void>> handleMissingRequestPartException(
		MissingServletRequestPartException exception,
		HttpServletRequest request
	) {
		logClientRequestFailure(request);
		String errorMessage = "필수 요청 파일 또는 파트가 누락되었습니다. ("
			+ exception.getRequestPartName()
			+ ")";
		return failure(CommonErrorCode.INVALID_INPUT, errorMessage);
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

	private ResponseEntity<BaseResponse<Void>> failure(ErrorCode errorCode, HttpHeaders headers) {
		return ResponseEntity
			.status(errorCode.getHttpStatus())
			.headers(headers)
			.body(BaseResponse.failure(errorCode));
	}

	private String firstValidationMessage(Stream<? extends MessageSourceResolvable> errors) {
		return errors
			.map(MessageSourceResolvable::getDefaultMessage)
			.filter(Objects::nonNull)
			.findFirst()
			.orElse(CommonErrorCode.INVALID_INPUT.getMessage());
	}

	private void logClientRequestFailure(HttpServletRequest request) {
		log.warn("Client request failed: {} {}", request.getMethod(), request.getRequestURI());
	}

	private void logUnexpectedException(Exception exception, HttpServletRequest request) {
		log.error(
			"Unexpected server error: {} {} ({})",
			request.getMethod(),
			request.getRequestURI(),
			exception.getClass().getSimpleName(),
			exception
		);
	}
}
