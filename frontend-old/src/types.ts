export interface ApiResponse<T>{success:boolean;message:string;data:T}
export type Dict=Record<string,any>
export interface GraphNode{id:string;name:string;type:'ROLE'|'SKILL';stack:string;meta:string}
export interface GraphLink{source:string;target:string;type:string;weight:number;confidence:number;evidenceCount:number}
