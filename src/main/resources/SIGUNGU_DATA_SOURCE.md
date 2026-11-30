# sigungu.csv 출처

- **내용**: 시군구 코드(행정안전부 5자리), 이름, 중심점 좌표(WGS84). 256개, 2026-10-01 행정구역 기준.
- **원자료**: [vuski/admdongkor](https://github.com/vuski/admdongkor) `ver20261001/HangJeongDong_ver20261001.geojson` (데이터 버전 2026.10.17)
  - 가공물 라이선스: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
  - 경계의 원자료: 통계청 통계지리정보서비스(SGIS)가 [공공누리 제1유형(출처표시)](https://www.kogl.or.kr/info/licenseType1.do)으로 개방한 행정동 경계
- **가공**: 행정동 폴리곤을 `sgg`(시군구 코드) 기준으로 묶어 면적 가중 중심점을 계산했다. 도로·행정청 소재지가 아닌 영역의 기하학적 중심이다.
- **재생성**: `scripts/build_sigungu_csv.py <geojson> <출력 csv>`. 행정구역은 분기마다(1·4·7·10월) 바뀔 수 있다.
