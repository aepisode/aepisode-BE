package org.sopt.aepisode.global.ai.repository;

import org.sopt.aepisode.global.ai.entity.AppSetting;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppSettingRepository extends Repository<AppSetting, String> {

    @Query("SELECT a.enabled FROM AppSetting a WHERE a.settingKey = :settingKey")
    Optional<Boolean> findEnabled(@Param("settingKey") String settingKey);
}
