package org.sopt.aepisode.script.service;

// 대본 만들기를 뒤에서 실행하도록 맡긴다. 접수한 대본이 DB에 저장된 뒤에 불러야 한다.
public interface ScriptGenerationRequester {

	void request(Long scriptId);
}
