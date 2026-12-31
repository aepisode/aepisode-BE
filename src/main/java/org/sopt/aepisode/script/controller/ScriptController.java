package org.sopt.aepisode.script.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.script.dto.CreateScriptRequest;
import org.sopt.aepisode.script.dto.CreateScriptResponse;
import org.sopt.aepisode.script.dto.ScriptResponse;
import org.sopt.aepisode.script.service.ScriptService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/scripts")
@RequiredArgsConstructor
public class ScriptController {

	private final ScriptService scriptService;
	private final AuthenticatedUserService authenticatedUserService;

	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	public BaseResponse<CreateScriptResponse> createScript(
			@RequestHeader("Idempotency-Key") UUID idempotencyKey,
			@Valid @RequestBody CreateScriptRequest request
	) {
		Long guardianId = authenticatedUserService.getCurrentUserId();
		return BaseResponse.success(scriptService.createScript(guardianId, idempotencyKey, request.worry()));
	}

	@GetMapping("/{scriptId}")
	public BaseResponse<ScriptResponse> getScript(@PathVariable Long scriptId) {
		return BaseResponse.success(scriptService.getScript(authenticatedUserService.getCurrentUserId(), scriptId));
	}
}
