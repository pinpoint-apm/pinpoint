export namespace GetScatter {
  export interface Parameters {
    application?: string;
    serviceTypeName?: string;
    from?: number;
    to?: number;
    limit?: number;
    filter?: string;
    xGroupUnit?: number;
    yGroupUnit?: number;
    backwardDirection?: boolean;
  }

  export interface Response {
    currentServerTime: number;
    from: number;
    to: number;
    scatter: Scatter;
    complete: boolean;
    resultFrom: number;
    resultTo: number;
  }

  export interface Scatter {
    metadata: Metadata;
    dotList: Dot[];
  }

  // A number `transactionId` is the sequence of a Pinpoint v1 id, the metadata has the rest of the id.
  // A string `transactionId` is the complete id.
  export type Dot = [
    x: number,
    y: number,
    metadataKey: number,
    transactionId: number | string,
    status: number,
    dotSize: number,
  ];

  export interface Metadata {
    [key: number]: [string, string, number];
  }
}
