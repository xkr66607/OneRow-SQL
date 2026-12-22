export interface Prompt {
  question: string
  options?: string[]
  correct?: number
  explain: string
  feedback?: string[]
  points?: number
  rubric?: string[]
  lesson?: string
  hint?: string
  listen?: string
  speak?: boolean
}
export interface Topic {
  id: string
  title: string
  elective: boolean
  electivePart?: string
  prereq: string[]
  sources?: string[]
  question: string
  concept: string
  conditions: string
  example: string
  trap: string
  steps?: Prompt[]
  training: Prompt
  transfer: Prompt
  tasks?: Prompt[]
}
export interface Unit {
  id: string
  title: string
  book: string
  lessons: Topic[]
  summary: string
  challenge: Prompt
  tasks?: Prompt[]
}
export interface Reference {
  id: string
  title: string
  url: string
  proof: string
  rights: string
  checked?: string
  access?: string
}
export interface Edition {
  id: string
  title: string
  authors: string
  publisher: string
  edition: string
  isbn: string
  source: string
}
export interface TestForm {
  title: string
  scope: string
  review: string
  tasks: Prompt[]
  minutes?: number
}
export interface CourseInfo {
 id:string
 title:string
 aliases:string[]
 group:string
 scope:string
 version:string
 editions:Omit<Edition,'id'|'source'>[]
 chapters:{id:string;title:string;book:string;lessons:{id:string;title:string;elective:boolean;electivePart?:string}[]}[]
 exams:{title:string;count:number}[]
 elective:number
 training:number
 examItems:number
 objective:number
 open:number
 bytes:number
 sha256:string
 access?:Partial<Record<string,string>>
}
export interface Syllabus {
  id: string
  title: string
  aliases: string[]
  group: string
  scope: string
  version: string
  sources: Reference[]
  books: Edition[]
  chapters: Unit[]
  exams: TestForm[]
  objectives?: string
  prerequisite?: string
  hours?: number
}
