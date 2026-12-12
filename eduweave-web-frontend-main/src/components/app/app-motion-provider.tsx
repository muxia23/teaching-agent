import type { PropsWithChildren } from "react";
import { LazyMotion, MotionConfig, domAnimation } from "motion/react";

export function AppMotionProvider({ children }: PropsWithChildren) {
  return (
    <LazyMotion features={domAnimation} strict>
      <MotionConfig reducedMotion="user">{children}</MotionConfig>
    </LazyMotion>
  );
}
