package com.feelshorts.collect;

import java.util.Map;
import java.util.TreeMap;

/** 한 번의 수집 실행 결과. 로그와 수동 실행 출력에 쓴다 (비밀값 없음). */
public class CollectionReport {

    public int searchCalls;
    public int playlistCalls;
    public int skippedByCooldown;
    public int failedSources;
    /** 소스들이 돌려준 영상 id 수 (이번 실행 안에서 겹친 것은 한 번만 센다). */
    public int candidates;
    public int duplicatesInRun;
    /** 이미 videos 에 있어서 뺀 수. */
    public int duplicatesInDb;
    /** videos.list 에 응답이 없는 id (삭제·비공개). */
    public int missing;
    public final Map<String, Integer> rejected = new TreeMap<>();
    public int saved;
    public int excludeCandidates;
    public int needsHumanCheck;
    public int quotaUsedToday;
    /** null 이면 정상 종료, 아니면 중간에 멈춘 이유. */
    public String stoppedReason;

    void reject(String reason) {
        rejected.merge(reason, 1, Integer::sum);
    }

    @Override
    public String toString() {
        return "수집 결과: 검색 " + searchCalls + "회, 재생목록 " + playlistCalls + "회, 쿨다운으로 건너뜀 " + skippedByCooldown
                + ", 실패한 소스 " + failedSources + ", 후보 " + candidates + ", 중복(실행 내) " + duplicatesInRun
                + ", 중복(DB) " + duplicatesInDb + ", 응답 없음 " + missing + ", 탈락 " + rejected
                + ", 저장 " + saved + " (제외 후보 " + excludeCandidates + ", 길이 확인 필요 " + needsHumanCheck + ")"
                + ", 오늘 쿼터 사용 " + quotaUsedToday + "유닛"
                + (stoppedReason == null ? "" : ", 중단: " + stoppedReason);
    }
}
