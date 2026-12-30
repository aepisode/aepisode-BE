package org.sopt.aepisode.global.ai.repository;

import org.sopt.aepisode.global.ai.entity.AppSetting;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppSettingRepository extends Repository<AppSetting, String> {

    // findById는 같은 트랜잭션에서 처음 읽은 값을 다시 줄 수 있어, 값만 골라 매번 DB에서 읽는다.
    @Query("SELECT a.enabled FROM AppSetting a WHERE a.settingKey = :settingKey")
    Optional<Boolean> findEnabled(@Param("settingKey") String settingKey);
}
