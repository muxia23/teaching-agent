import type { Transition, Variants } from "motion/react";

export const ewMotionEase = [0.22, 1, 0.36, 1] as const;

export const ewMotionTransition: Transition = {
  duration: 0.38,
  ease: ewMotionEase,
};

export const ewMotionSpring: Transition = {
  type: "spring",
  stiffness: 320,
  damping: 30,
  mass: 0.9,
};

export const ewStaggerContainerVariants: Variants = {
  hidden: { opacity: 0 },
  show: {
    opacity: 1,
    transition: {
      delayChildren: 0.04,
      staggerChildren: 0.06,
    },
  },
};

export const ewStaggerItemVariants: Variants = {
  hidden: { opacity: 0, y: 10, scale: 0.995 },
  show: {
    opacity: 1,
    y: 0,
    scale: 1,
    transition: ewMotionTransition,
  },
};

export const ewPanelVariants: Variants = {
  hidden: { opacity: 0, y: 10, scale: 0.994 },
  show: {
    opacity: 1,
    y: 0,
    scale: 1,
    transition: ewMotionTransition,
  },
  exit: {
    opacity: 0,
    y: -8,
    scale: 0.994,
    transition: {
      duration: 0.22,
      ease: ewMotionEase,
    },
  },
};

export const ewCollapseVariants: Variants = {
  hidden: {
    opacity: 0,
    height: 0,
  },
  show: {
    opacity: 1,
    height: "auto",
    transition: {
      height: {
        duration: 0.28,
        ease: ewMotionEase,
      },
      opacity: {
        duration: 0.2,
        ease: ewMotionEase,
      },
    },
  },
  exit: {
    opacity: 0,
    height: 0,
    transition: {
      height: {
        duration: 0.24,
        ease: ewMotionEase,
      },
      opacity: {
        duration: 0.16,
        ease: ewMotionEase,
      },
    },
  },
};
