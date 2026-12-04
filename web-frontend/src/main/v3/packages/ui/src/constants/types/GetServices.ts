export namespace GetServices {
  export type Response = string[];
}

export namespace PostService {
  export interface Body {
    serviceName: string;
  }
  export interface Response {
    result: string;
  }
}

export namespace DeleteService {
  export interface Parameters {
    /**
     * 삭제할 service. 선택된 service가 아닐 수 있다. `serviceName`은 선택된 service를 뜻하는
     * 예약된 키(인터셉터와 백엔드 `@ServiceParam`이 사용)라서 다른 이름을 쓴다.
     */
    targetServiceName: string;
  }
  export interface Response {
    result: string;
  }
}
