package org.sopt.aepisode.child.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.child.dto.request.CreateChildRequest;
import org.sopt.aepisode.child.dto.response.CreateChildResponse;
import org.sopt.aepisode.child.service.ChildService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/children")
@RequiredArgsConstructor
public class ChildController {

    private final ChildService childService;
    private final AuthenticatedUserService authenticatedUserService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<CreateChildResponse> createChild(@Valid @RequestBody CreateChildRequest request) {
        Long guardianId = authenticatedUserService.getCurrentUserId();
        return BaseResponse.success(childService.createChild(guardianId, request));
    }
}
